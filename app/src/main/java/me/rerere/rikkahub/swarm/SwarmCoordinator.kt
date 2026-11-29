package me.rerere.rikkahub.swarm

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.service.ChatService
import me.rerere.rikkahub.subagent.SubAgentEngine
import me.rerere.rikkahub.subagent.SubAgentRequest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

private const val SWARM_TAG = "SwarmCoordinator"
private const val MAX_SWARM_POSTS = 24
private val MENTION_REGEX = Regex("@([A-Za-z0-9_-]+)")

/**
 * Event-driven Antigravity-style `/swarm` coordinator built around a Shared Message Board
 * with `@mention` sleep/wake routing.
 *
 * - Every brief, progress update, diff review, and verification result is posted publicly
 *   to the board via `swarm_post`.
 * - Idle workers sleep at zero token cost; mentioning `@name` (or `@all`) wakes that
 *   exact worker with the unread board posts via [SubAgentEngine].
 * - Mentioning `@coordinator` wakes the parent conversation via [ChatService.sendMessage].
 * - A coordinator post starting with `[done]` (without mentions) finishes the swarm and
 *   retires active workers into `RETIRED`.
 */
class SwarmCoordinator(
    private val swarmPreferences: SwarmPreferences,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sessions = MutableStateFlow<Map<Uuid, SwarmSessionState>>(emptyMap())
    private val activeWorkerJobs = ConcurrentHashMap<String, Job>()
    private val parentAssistants = ConcurrentHashMap<Uuid, String>()

    private val chatService: ChatService by lazy {
        org.koin.java.KoinJavaComponent.getKoin().get<ChatService>()
    }

    private val subAgentEngine: SubAgentEngine by lazy {
        org.koin.java.KoinJavaComponent.getKoin().get<SubAgentEngine>()
    }

    fun observeSwarm(conversationId: Uuid): Flow<SwarmSessionState?> =
        sessions.map { it[conversationId] }.distinctUntilChanged()

    fun currentSwarm(conversationId: Uuid): SwarmSessionState? =
        sessions.value[conversationId]

    fun registerParentAssistant(conversationId: Uuid, assistantId: String) {
        parentAssistants[conversationId] = assistantId
    }

    fun startSwarm(
        conversationId: Uuid,
        title: String,
        specs: List<SwarmMemberSpec>,
        coordinatorModelLabel: String? = null,
    ): SwarmSessionState {
        stopSwarm(conversationId)
        val now = System.currentTimeMillis()
        val modelCfg = swarmPreferences.config.value

        val normalizedMembers = buildList {
            add(
                SwarmMember(
                    name = "coordinator",
                    role = SwarmRole.COORDINATOR,
                    brief = "Main conversation coordinator: splits work, routes handoffs, never edits code directly.",
                    modelId = modelCfg.orchestratorModelId?.toString(),
                    modelLabel = coordinatorModelLabel ?: "coordinator",
                    status = SwarmMemberStatus.ACTIVE,
                )
            )
            specs.forEach { spec ->
                val cleanName = spec.name.trim().removePrefix("@").lowercase()
                    .replace(Regex("[^a-z0-9_-]"), "-")
                    .trim('-')
                    .ifEmpty { "worker" }
                if (cleanName == "coordinator" || any { it.name == cleanName }) return@forEach
                val resolvedModelId = spec.modelId ?: when (spec.role) {
                    SwarmRole.VERIFIER -> modelCfg.verifierModelId?.toString()
                    SwarmRole.COORDINATOR -> modelCfg.orchestratorModelId?.toString()
                    else -> modelCfg.workerModelId?.toString()
                }
                add(
                    SwarmMember(
                        name = cleanName,
                        role = spec.role,
                        brief = spec.brief.trim(),
                        modelId = resolvedModelId,
                        modelLabel = resolvedModelId?.take(12) ?: spec.role.label.lowercase(),
                        status = SwarmMemberStatus.SLEEPING,
                    )
                )
            }
        }

        val initial = SwarmSessionState(
            id = "swarm_${UUID.randomUUID().toString().take(8)}",
            conversationId = conversationId,
            title = title.trim().ifEmpty { "Swarm Session" },
            isLive = true,
            startedAtMs = now,
            members = normalizedMembers,
            posts = emptyList(),
        )
        sessions.update { it + (conversationId to initial) }

        // Post each member's public brief onto the Shared Message Board and wake them
        normalizedMembers.filter { it.name != "coordinator" }.forEach { member ->
            if (member.brief.isNotBlank()) {
                postToBoard(
                    conversationId = conversationId,
                    sender = "coordinator",
                    message = "@${member.name} ${member.brief}",
                )
            }
        }
        return sessions.value[conversationId] ?: initial
    }

    fun postToBoard(
        conversationId: Uuid,
        sender: String,
        message: String,
    ): SwarmPost {
        val cleanSender = sender.trim().removePrefix("@").lowercase().ifEmpty { "coordinator" }
        val trimmedBody = message.trim()
        val now = System.currentTimeMillis()
        val rawMentions = MENTION_REGEX.findAll(trimmedBody)
            .map { it.groupValues[1].lowercase() }
            .distinct()
            .toList()
        val isAll = "all" in rawMentions
        val explicitDone = cleanSender == "coordinator" && trimmedBody.startsWith("[done]", ignoreCase = true)

        lateinit var createdPost: SwarmPost
        var targetsToWake: List<SwarmMember> = emptyList()
        var wakeCoordinator = false
        var hitRoundCap = false

        sessions.update { map ->
            val current = map[conversationId] ?: SwarmSessionState(
                id = "swarm_${UUID.randomUUID().toString().take(8)}",
                conversationId = conversationId,
                title = "Swarm Session",
                isLive = true,
                startedAtMs = now,
                members = listOf(
                    SwarmMember(
                        name = "coordinator",
                        role = SwarmRole.COORDINATOR,
                        brief = "Coordinator",
                        status = SwarmMemberStatus.ACTIVE,
                    )
                ),
            )
            val nextId = (current.posts.maxOfOrNull { it.id } ?: 0) + 1
            hitRoundCap = !explicitDone && nextId >= MAX_SWARM_POSTS
            val isDone = explicitDone || hitRoundCap
            val memberNames = current.members.map { it.name }.toSet()
            val recipients = if (isAll) {
                current.members
                    .filter { it.name != cleanSender && it.status != SwarmMemberStatus.RETIRED }
                    .map { it.name }
            } else {
                rawMentions.filter { it in memberNames && it != cleanSender }
            }

            val finalBody = if (hitRoundCap) {
                "[done] $trimmedBody\n\n(Swarm auto-completed at max board cap of $MAX_SWARM_POSTS posts.)"
            } else {
                trimmedBody
            }

            createdPost = SwarmPost(
                id = nextId,
                sender = cleanSender,
                recipients = if (hitRoundCap) emptyList() else recipients,
                isAllMention = isAll && !hitRoundCap,
                body = finalBody,
                isDoneMarker = isDone,
                createdAtMs = now,
            )

            val updatedMembers = current.members.map { member ->
                when {
                    isDone && member.name != "coordinator" -> member.copy(status = SwarmMemberStatus.RETIRED)
                    member.name == cleanSender -> member.copy(
                        status = SwarmMemberStatus.SLEEPING,
                        lastPostId = nextId,
                        lastPostPreview = finalBody.take(120),
                        postCount = member.postCount + 1,
                        lastReadPostId = nextId,
                    )
                    !isDone && member.name in recipients && member.status != SwarmMemberStatus.RETIRED -> {
                        member.copy(status = SwarmMemberStatus.ACTIVE)
                    }
                    else -> member
                }
            }

            if (!isDone) {
                targetsToWake = updatedMembers.filter {
                    it.name in recipients && it.name != "coordinator" && it.status != SwarmMemberStatus.RETIRED
                }
                wakeCoordinator = "coordinator" in recipients && cleanSender != "coordinator"
            } else if (hitRoundCap) {
                wakeCoordinator = true
            }

            map + (conversationId to current.copy(
                isLive = if (isDone) false else current.isLive,
                finishedAtMs = if (isDone) now else current.finishedAtMs,
                members = updatedMembers,
                posts = current.posts + createdPost,
            ))
        }

        // Event-driven wake-up routing (suppressed if round cap or [done] ended the swarm)
        targetsToWake.forEach { worker ->
            wakeWorker(conversationId, worker, createdPost)
        }
        if (wakeCoordinator) {
            wakeCoordinatorSession(conversationId, createdPost)
        }
        return createdPost
    }

    fun retireMember(conversationId: Uuid, memberName: String): Boolean {
        val target = memberName.trim().removePrefix("@").lowercase()
        var retired = false
        sessions.update { map ->
            val current = map[conversationId] ?: return@update map
            val updated = current.members.map { m ->
                if (m.name == target && m.name != "coordinator") {
                    retired = true
                    m.copy(status = SwarmMemberStatus.RETIRED)
                } else m
            }
            map + (conversationId to current.copy(members = updated))
        }
        activeWorkerJobs.remove("${conversationId}_$target")?.cancel()
        return retired
    }

    fun stopSwarm(conversationId: Uuid) {
        val prefix = "${conversationId}_"
        activeWorkerJobs.keys.filter { it.startsWith(prefix) }.forEach { key ->
            activeWorkerJobs.remove(key)?.cancel()
        }
        sessions.update { map ->
            val current = map[conversationId] ?: return@update map
            map + (conversationId to current.copy(
                isLive = false,
                finishedAtMs = current.finishedAtMs ?: System.currentTimeMillis(),
                members = current.members.map { m ->
                    if (m.name == "coordinator") m.copy(status = SwarmMemberStatus.SLEEPING)
                    else m.copy(status = SwarmMemberStatus.RETIRED)
                },
            ))
        }
    }

    private fun wakeWorker(conversationId: Uuid, worker: SwarmMember, triggerPost: SwarmPost) {
        val jobKey = "${conversationId}_${worker.name}"
        val parentAssistantId = parentAssistants[conversationId].orEmpty()
        val state = sessions.value[conversationId] ?: return
        val recentBoard = state.posts.takeLast(12).joinToString("\n\n") { post ->
            val toPart = if (post.recipients.isNotEmpty()) {
                " -> " + post.recipients.joinToString(" ") { "@$it" }
            } else ""
            "#${post.id} @${post.sender}$toPart:\n${post.body}"
        }
        val roster = state.members
            .filter { it.status != SwarmMemberStatus.RETIRED }
            .joinToString(", ") { "@${it.name} (${it.role.label})" }

        val workerPrompt = buildString {
            appendLine("You are swarm member `@${worker.name}` (${worker.role.label}) in swarm \"${state.title}\".")
            appendLine("Active swarm roster: $roster")
            appendLine("Your brief: ${worker.brief}")
            appendLine()
            appendLine("Recent Shared Message Board:")
            appendLine(recentBoard)
            appendLine()
            appendLine("You were woken by #${triggerPost.id} from @${triggerPost.sender}.")
            appendLine("Complete your part cleanly and reply with a concise board post starting with `@<target>` (e.g. `@verifier` for review or `@coordinator` when verified/done).")
        }

        val job = scope.launch {
            try {
                val req = SubAgentRequest(
                    task = workerPrompt,
                    modelId = worker.modelId,
                    runInBackground = false,
                    label = "@${worker.name} (${worker.role.label})",
                )
                when (val res = subAgentEngine.dispatch(parentAssistantId, conversationId.toString(), req)) {
                    is SubAgentEngine.DispatchResult.Ok -> {
                        val output = res.run.result?.trim().orEmpty()
                        val error = res.run.error?.trim()
                        val postBody = when {
                            output.isNotBlank() -> output
                            !error.isNullOrBlank() -> "@coordinator Encountered error: $error"
                            else -> "@coordinator Completed assigned work for #${triggerPost.id}."
                        }
                        if (sessions.value[conversationId]?.isLive == true) {
                            postToBoard(conversationId, worker.name, postBody)
                        }
                    }
                    is SubAgentEngine.DispatchResult.Reject -> {
                        Log.w(SWARM_TAG, "Worker @${worker.name} dispatch rejected: ${res.detail}")
                        if (sessions.value[conversationId]?.isLive == true) {
                            postToBoard(
                                conversationId,
                                worker.name,
                                "@coordinator Could not start worker (${res.error}): ${res.detail}",
                            )
                        }
                    }
                }
            } catch (e: Throwable) {
                Log.w(SWARM_TAG, "Worker @${worker.name} failed", e)
            } finally {
                activeWorkerJobs.remove(jobKey)
            }
        }
        activeWorkerJobs[jobKey] = job
    }

    private fun wakeCoordinatorSession(conversationId: Uuid, post: SwarmPost) {
        val msg = "[Swarm Board #${post.id} from @${post.sender}]\n${post.body}\n\nRespond on the board via `swarm_post` (prefix with `[done]` when all work is verified and complete)."
        chatService.sendMessage(
            conversationId = conversationId,
            content = listOf(UIMessagePart.Text(msg)),
            answer = true,
        )
    }

    fun createSwarmTools(conversationId: Uuid): List<Tool> = listOf(
        Tool(
            name = "swarm_create",
            description = "Create a /swarm session with named workers and a verifier on a Shared Message Board. Posts each member's public brief and wakes them in parallel.",
            parameters = {
                InputSchema.Obj(
                    properties = buildJsonObject {
                        put("title", buildJsonObject {
                            put("type", "string")
                            put("description", "Short title for the swarm session (e.g. 'stats and dedupe packages').")
                        })
                        put("members", buildJsonObject {
                            put("type", "array")
                            put("description", "List of named swarm members (workers, verifier, monitor).")
                            put("items", buildJsonObject {
                                put("type", "object")
                                put("properties", buildJsonObject {
                                    put("name", buildJsonObject { put("type", "string") })
                                    put("role", buildJsonObject { put("type", "string") })
                                    put("brief", buildJsonObject { put("type", "string") })
                                    put("model_id", buildJsonObject { put("type", "string") })
                                })
                                put("required", buildJsonArray {
                                    add(kotlinx.serialization.json.JsonPrimitive("name"))
                                    add(kotlinx.serialization.json.JsonPrimitive("brief"))
                                })
                            })
                        })
                    },
                    required = listOf("title", "members"),
                )
            },
            needsApproval = { false },
            execute = { args ->
                val obj = args.jsonObject
                val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: "Swarm Session"
                val membersArr = obj["members"]?.jsonArray ?: error("members array is required")
                val specs = membersArr.map { el ->
                    val m = el.jsonObject
                    SwarmMemberSpec(
                        name = m["name"]?.jsonPrimitive?.contentOrNull ?: "worker",
                        role = SwarmRole.fromWire(m["role"]?.jsonPrimitive?.contentOrNull),
                        brief = m["brief"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        modelId = m["model_id"]?.jsonPrimitive?.contentOrNull,
                    )
                }
                val state = startSwarm(conversationId, title, specs)
                listOf(
                    UIMessagePart.Text(
                        buildJsonObject {
                            put("swarm_id", state.id)
                            put("title", state.title)
                            put("member_count", state.members.size)
                            put("post_count", state.posts.size)
                        }.toString()
                    )
                )
            },
        ),
        Tool(
            name = "swarm_post",
            description = "Post a message to the Shared Swarm Board. Use @name or @all to wake specific workers/verifier, or start with '[done]' (with no mention) to complete the swarm and retire workers.",
            parameters = {
                InputSchema.Obj(
                    properties = buildJsonObject {
                        put("message", buildJsonObject {
                            put("type", "string")
                            put("description", "Message body with optional @mentions (e.g. '@verifier check #4') or '[done] summary'.")
                        })
                    },
                    required = listOf("message"),
                )
            },
            needsApproval = { false },
            execute = { args ->
                val msg = args.jsonObject["message"]?.jsonPrimitive?.contentOrNull
                    ?: error("message is required")
                val post = postToBoard(conversationId, "coordinator", msg)
                listOf(
                    UIMessagePart.Text(
                        buildJsonObject {
                            put("post_id", post.id)
                            put("done", post.isDoneMarker)
                            put("recipients", buildJsonArray {
                                post.recipients.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                            })
                        }.toString()
                    )
                )
            },
        ),
        Tool(
            name = "swarm_read_board",
            description = "Read posts from this conversation's Shared Swarm Board.",
            parameters = {
                InputSchema.Obj(
                    properties = buildJsonObject {
                        put("since_post_id", buildJsonObject {
                            put("type", "integer")
                            put("description", "Optional post id to read only newer posts.")
                        })
                    },
                    required = emptyList(),
                )
            },
            needsApproval = { false },
            execute = { args ->
                val since = args.jsonObject["since_post_id"]?.jsonPrimitive?.intOrNull ?: 0
                val state = currentSwarm(conversationId)
                val posts = state?.posts?.filter { it.id > since }.orEmpty()
                listOf(
                    UIMessagePart.Text(
                        buildJsonObject {
                            put("live", state?.isLive ?: false)
                            put("posts", buildJsonArray {
                                posts.forEach { p ->
                                    addJsonObject {
                                        put("id", p.id)
                                        put("sender", p.sender)
                                        put("body", p.body)
                                    }
                                }
                            })
                        }.toString()
                    )
                )
            },
        ),
        Tool(
            name = "swarm_retire_member",
            description = "Retire a finished swarm worker into the RETIRED roster.",
            parameters = {
                InputSchema.Obj(
                    properties = buildJsonObject {
                        put("name", buildJsonObject {
                            put("type", "string")
                            put("description", "Worker name without @.")
                        })
                    },
                    required = listOf("name"),
                )
            },
            needsApproval = { false },
            execute = { args ->
                val name = args.jsonObject["name"]?.jsonPrimitive?.contentOrNull
                    ?: error("name is required")
                val retired = retireMember(conversationId, name)
                listOf(
                    UIMessagePart.Text(
                        buildJsonObject {
                            put("name", name)
                            put("retired", retired)
                        }.toString()
                    )
                )
            },
        ),
    )

    companion object {
        fun buildCoordinatorPrompt(task: String): String = buildString {
            appendLine("<swarm-coordinator>")
            appendLine("You are now the COORDINATOR of an Antigravity-style /swarm.")
            appendLine("- Do NOT write implementation code or run build/test commands yourself.")
            appendLine("- Call `swarm_create(title, members)` to spawn named workers on non-overlapping slices plus a `@verifier` (role: verifier) to review diffs and run tests.")
            appendLine("- Everyone communicates publicly on the Shared Message Board via `swarm_post` using `@name` or `@all` mentions (idle workers sleep for free until mentioned).")
            appendLine("- Once `@verifier` confirms all checks pass, call `swarm_post` starting with `[done] <summary>` (with no `@mention`) to finish the swarm and retire workers, then report the final result to the user.")
            appendLine("</swarm-coordinator>")
            appendLine()
            append("Swarm task: ")
            append(task.trim())
        }
    }
}
