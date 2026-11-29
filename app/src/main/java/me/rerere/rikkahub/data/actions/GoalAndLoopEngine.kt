package me.rerere.rikkahub.data.actions

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart

const val GOAL_UPDATE_TOOL_NAME = "goal_update"
const val GOAL_COMPLETE_TOOL_NAME = "goal_complete"

data class GoalMilestone(
    val id: String,
    val title: String,
    val done: Boolean = false,
)

data class ActiveGoalState(
    val goal: String,
    val planTitle: String? = null,
    val milestones: List<GoalMilestone> = emptyList(),
    val statusNote: String? = null,
    val iteration: Int = 1,
    val maxIterations: Int = 6,
    val completed: Boolean = false,
    val completionSummary: String? = null,
) {
    val completedMilestoneCount: Int get() = milestones.count { it.done }
    val totalMilestoneCount: Int get() = milestones.size
    val nextOpenMilestone: GoalMilestone? get() = milestones.firstOrNull { !it.done }
}

data class ActiveLoopState(
    val intervalMs: Long,
    val intervalLabel: String,
    val prompt: String,
    val runCount: Int = 0,
    val nextRunAtMs: Long = 0L,
)

fun createGoalUpdateTool(
    onGoalUpdated: (planTitle: String?, milestones: List<GoalMilestone>, statusNote: String?) -> Unit,
): Tool = Tool(
    name = GOAL_UPDATE_TOOL_NAME,
    description = """
        Define or update the structured checklist of concrete milestones for the active /goal.
        Call this FIRST to formulate 2-6 verifiable milestones, and call it IMMEDIATELY after
        finishing EACH individual milestone (before starting the next one) to mark that milestone
        done=true and update status_note. Never batch multiple milestone check-offs at the end.
    """.trimIndent().replace("\n", " "),
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("title", buildJsonObject {
                    put("type", "string")
                    put("description", "Short, clear title for the goal (e.g. 'Apple-themed web calculator').")
                })
                put("status_note", buildJsonObject {
                    put("type", "string")
                    put("description", "Optional brief one-line status of what you are doing right now.")
                })
                put("milestones", buildJsonObject {
                    put("type", "array")
                    put("description", "Ordered list of 2-6 concrete verifiable milestones.")
                    put("items", buildJsonObject {
                        put("type", "object")
                        put("properties", buildJsonObject {
                            put("id", buildJsonObject { put("type", "string") })
                            put("title", buildJsonObject { put("type", "string") })
                            put("done", buildJsonObject { put("type", "boolean") })
                        })
                        put("required", buildJsonArray {
                            add(JsonPrimitive("title"))
                            add(JsonPrimitive("done"))
                        })
                    })
                })
            },
            required = listOf("milestones"),
        )
    },
    needsApproval = { false },
    execute = { args ->
        val obj = args.jsonObject
        val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        val statusNote = obj["status_note"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        val milestones = obj["milestones"]?.jsonArray?.mapIndexedNotNull { idx, el ->
            val m = runCatching { el.jsonObject }.getOrNull() ?: return@mapIndexedNotNull null
            val mTitle = m["title"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                ?: return@mapIndexedNotNull null
            val mId = m["id"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                ?: "m${idx + 1}"
            val done = m["done"]?.jsonPrimitive?.booleanOrNull ?: false
            GoalMilestone(id = mId, title = mTitle, done = done)
        }.orEmpty()

        onGoalUpdated(title, milestones, statusNote)
        val doneCount = milestones.count { it.done }
        listOf(
            UIMessagePart.Text(
                buildJsonObject {
                    put("goal_updated", true)
                    put("completed_milestones", doneCount)
                    put("total_milestones", milestones.size)
                }.toString()
            )
        )
    },
)

fun createGoalCompleteTool(
    onGoalCompleted: (summary: String, verification: String?) -> Unit,
): Tool = Tool(
    name = GOAL_COMPLETE_TOOL_NAME,
    description = """
        Signal that the active /goal objective has been completely finished and verified.
        Call this ONLY after all milestones are done and verified against real tool output.
    """.trimIndent().replace("\n", " "),
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("summary", buildJsonObject {
                    put("type", "string")
                    put("description", "Concise summary of what was accomplished to satisfy the goal.")
                })
                put("verification", buildJsonObject {
                    put("type", "string")
                    put("description", "How the result was verified (tests, builds, checks).")
                })
            },
            required = listOf("summary"),
        )
    },
    needsApproval = { false },
    execute = { args ->
        val obj = args.jsonObject
        val summary = obj["summary"]?.jsonPrimitive?.contentOrNull?.trim()
            ?.takeIf { it.isNotEmpty() } ?: "Goal completed."
        val verification = obj["verification"]?.jsonPrimitive?.contentOrNull?.trim()
        onGoalCompleted(summary, verification)
        listOf(
            UIMessagePart.Text(
                buildJsonObject {
                    put("goal_completed", true)
                    put("summary", summary)
                }.toString()
            )
        )
    },
)

fun buildGoalModeSystemAddendum(state: ActiveGoalState): String = buildString {
    appendLine("<active-goal>")
    appendLine("Objective: ${state.planTitle ?: state.goal}")
    if (state.milestones.isEmpty()) {
        appendLine("Step 1: Immediately call `goal_update` to write your own crisp goal title and 2-6 concrete, verifiable milestones for this objective.")
    } else {
        appendLine("Current Milestones (${state.completedMilestoneCount}/${state.totalMilestoneCount} done):")
        state.milestones.forEach { m ->
            val mark = if (m.done) "x" else " "
            appendLine("- [$mark] ${m.title}")
        }
    }
    appendLine("Rules:")
    appendLine("- CRITICAL: Immediately after completing EACH individual milestone — BEFORE starting the next milestone — you MUST call `goal_update` to mark that milestone `done: true` and set `status_note` to the next milestone. Never wait until the end to check off multiple milestones in one batch.")
    appendLine("- When every milestone is verified against real tool output, call `goal_complete` with a concise summary.")
    appendLine("- If genuinely blocked on missing user input or credentials, use `ask_user` instead of guessing.")
    append("</active-goal>")
}

/**
 * Parses `/loop <interval> <prompt>` syntax such as `30s check status`, `5m check build`, or `1h poll API`.
 * Clamps interval to 15s .. 24h so runaway 1ms loops cannot happen.
 */
fun parseLoopSpecification(raw: String): Triple<Long, String, String>? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val match = Regex("^(\\d+)([smhSMH])\\s+(.+)$", RegexOption.DOT_MATCHES_ALL).find(trimmed)
        ?: return null
    val amount = match.groupValues[1].toLongOrNull() ?: return null
    val unit = match.groupValues[2].lowercase()
    val prompt = match.groupValues[3].trim()
    if (prompt.isEmpty() || amount <= 0L) return null
    val rawMs = when (unit) {
        "s" -> amount * 1_000L
        "m" -> amount * 60_000L
        "h" -> amount * 3_600_000L
        else -> return null
    }
    val clampedMs = rawMs.coerceIn(15_000L, 24L * 3_600_000L)
    val label = "${amount}${unit}"
    return Triple(clampedMs, label, prompt)
}
