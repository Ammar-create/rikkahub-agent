package me.rerere.rikkahub.data.actions

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import java.util.UUID
import kotlin.uuid.Uuid

private val Context.agentArtifactsDataStore by preferencesDataStore(name = "agent_artifacts_prefs")

private const val ARTIFACT_TAG = "ArtifactRepository"
const val SAVE_ARTIFACT_TOOL_NAME = "save_artifact"

@Serializable
enum class ArtifactKind(val wireValue: String, val label: String) {
    PLAN("plan", "Plan"),
    WALKTHROUGH("walkthrough", "Walkthrough"),
    GUIDE("guide", "Guide"),
    REPORT("report", "Report");

    companion object {
        fun fromWireValue(raw: String?): ArtifactKind = when (raw?.trim()?.lowercase()) {
            "plan", "plans" -> PLAN
            "walkthrough", "walkthroughs" -> WALKTHROUGH
            "guide", "guides" -> GUIDE
            "report", "reports" -> REPORT
            else -> GUIDE
        }
    }
}

@Serializable
data class ConversationArtifact(
    val id: String = UUID.randomUUID().toString(),
    val conversationId: String,
    val title: String,
    val kind: ArtifactKind = ArtifactKind.GUIDE,
    val summary: String = "",
    val contentMarkdown: String,
    val createdAtMs: Long = System.currentTimeMillis(),
)

/**
 * Persistent vault for structured Markdown artifacts generated during conversations
 * (Plans from `submit_plan`, plus Walkthroughs, Guides, and Reports from `save_artifact`).
 */
class ArtifactRepository(private val context: Context) {
    private val store = context.agentArtifactsDataStore
    private val artifactsKey = stringPreferencesKey("artifacts_list_v1")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _allArtifacts = MutableStateFlow<List<ConversationArtifact>>(emptyList())

    init {
        scope.launch {
            store.data
                .map { prefs -> decode(prefs[artifactsKey]) }
                .distinctUntilChanged()
                .collect { _allArtifacts.value = it }
        }
    }

    fun observeArtifacts(conversationId: Uuid): Flow<List<ConversationArtifact>> {
        val idStr = conversationId.toString()
        return _allArtifacts
            .map { list ->
                list.filter { it.conversationId == idStr }
                    .sortedByDescending { it.createdAtMs }
            }
            .distinctUntilChanged()
    }

    fun latestPlan(conversationId: Uuid): ConversationArtifact? {
        val idStr = conversationId.toString()
        return _allArtifacts.value
            .filter { it.conversationId == idStr && it.kind == ArtifactKind.PLAN }
            .maxByOrNull { it.createdAtMs }
    }

    suspend fun saveArtifact(artifact: ConversationArtifact): ConversationArtifact {
        store.edit { prefs ->
            val current = decode(prefs[artifactsKey]).toMutableList()
            val existingIdx = current.indexOfFirst { it.id == artifact.id }
            if (existingIdx >= 0) {
                current[existingIdx] = artifact
            } else {
                current.add(artifact)
            }
            // Keep store bounded to latest 200 artifacts across conversations
            val bounded = if (current.size > 200) {
                current.sortedByDescending { it.createdAtMs }.take(200)
            } else {
                current
            }
            prefs[artifactsKey] = json.encodeToString(bounded)
        }
        return artifact
    }

    fun saveArtifactAsync(artifact: ConversationArtifact) {
        scope.launch { saveArtifact(artifact) }
    }

    suspend fun deleteArtifact(id: String) {
        store.edit { prefs ->
            val updated = decode(prefs[artifactsKey]).filterNot { it.id == id }
            prefs[artifactsKey] = json.encodeToString(updated)
        }
    }

    private fun decode(raw: String?): List<ConversationArtifact> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<ConversationArtifact>>(raw) }
            .onFailure { Log.w(ARTIFACT_TAG, "Failed to decode artifacts", it) }
            .getOrDefault(emptyList())
    }
}

fun createSaveArtifactTool(
    conversationId: Uuid,
    artifactRepository: ArtifactRepository,
): Tool = Tool(
    name = SAVE_ARTIFACT_TOOL_NAME,
    description = """
        Save a structured Markdown artifact (plan, walkthrough, guide, or report) into this
        conversation's Artifacts Vault so the user can open, read, copy, or export it anytime
        via /artifacts. Use this after finishing a major task to leave a clean Walkthrough or Guide.
    """.trimIndent().replace("\n", " "),
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("title", buildJsonObject {
                    put("type", "string")
                    put("description", "Clear, descriptive title for the artifact.")
                })
                put("kind", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        add("plan")
                        add("walkthrough")
                        add("guide")
                        add("report")
                    })
                    put("description", "Artifact category: plan, walkthrough, guide, or report.")
                })
                put("summary", buildJsonObject {
                    put("type", "string")
                    put("description", "Short 1-2 sentence summary shown in the Artifacts Vault list.")
                })
                put("content_markdown", buildJsonObject {
                    put("type", "string")
                    put("description", "Full Markdown body of the artifact.")
                })
            },
            required = listOf("title", "kind", "content_markdown"),
        )
    },
    needsApproval = { false },
    execute = { args ->
        val params = args.jsonObject
        val title = params["title"]?.jsonPrimitive?.contentOrNull?.trim()
            ?.takeIf { it.isNotEmpty() } ?: error("title is required")
        val kind = ArtifactKind.fromWireValue(params["kind"]?.jsonPrimitive?.contentOrNull)
        val summary = params["summary"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val markdown = params["content_markdown"]?.jsonPrimitive?.contentOrNull?.trim()
            ?.takeIf { it.isNotEmpty() } ?: error("content_markdown is required")

        val saved = artifactRepository.saveArtifact(
            ConversationArtifact(
                conversationId = conversationId.toString(),
                title = title,
                kind = kind,
                summary = summary,
                contentMarkdown = markdown,
            )
        )
        listOf(
            UIMessagePart.Text(
                buildJsonObject {
                    put("saved", true)
                    put("artifact_id", saved.id)
                    put("title", saved.title)
                    put("kind", saved.kind.wireValue)
                }.toString()
            )
        )
    },
)
