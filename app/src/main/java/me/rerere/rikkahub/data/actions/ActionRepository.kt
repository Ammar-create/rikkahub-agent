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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.uuid.Uuid

private val Context.agentActionsDataStore by preferencesDataStore(name = "agent_actions_prefs")

private const val TAG = "ActionRepository"

@Serializable
private data class StoredActionsPayload(
    val builtInOverrides: Map<String, AgentAction> = emptyMap(),
    val customActions: List<AgentAction> = emptyList(),
)

/**
 * Single source of truth for Antigravity-style Actions (built-in editable overrides + custom
 * user actions) and per-conversation [AgentMode] (`Auto` / `Plan` / `Build`).
 */
class ActionRepository(private val context: Context) {
    private val store = context.agentActionsDataStore
    private val payloadKey = stringPreferencesKey("actions_payload_v1")
    private val modesKey = stringPreferencesKey("conversation_modes_v1")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _payload = MutableStateFlow(StoredActionsPayload())
    private val _actions = MutableStateFlow(BuiltInActions.all)
    val actions: StateFlow<List<AgentAction>> = _actions.asStateFlow()

    private val conversationModes = MutableStateFlow<Map<Uuid, AgentMode>>(emptyMap())

    init {
        // Seed persisted modes synchronously so a chat left in PLAN mode never wakes up
        // with editing tools unlocked after an app restart.
        runCatching {
            val initialPrefs = runBlocking(Dispatchers.IO) { store.data.first() }
            val initialPayload = decodePayload(initialPrefs[payloadKey])
            _payload.value = initialPayload
            _actions.value = mergeActions(initialPayload)
            conversationModes.value = decodeModes(initialPrefs[modesKey])
        }
        scope.launch {
            store.data
                .map { prefs -> decodePayload(prefs[payloadKey]) to decodeModes(prefs[modesKey]) }
                .distinctUntilChanged()
                .collect { (payload, modes) ->
                    _payload.value = payload
                    _actions.value = mergeActions(payload)
                    conversationModes.value = modes
                }
        }
    }

    fun isBuiltInCustomized(id: String): Boolean = id in _payload.value.builtInOverrides

    fun modeFlow(conversationId: Uuid): Flow<AgentMode> =
        conversationModes
            .map { it[conversationId] ?: AgentMode.AUTO }
            .distinctUntilChanged()

    fun currentMode(conversationId: Uuid?): AgentMode =
        if (conversationId == null) AgentMode.AUTO
        else conversationModes.value[conversationId] ?: AgentMode.AUTO

    fun setMode(conversationId: Uuid, mode: AgentMode) {
        conversationModes.update { it + (conversationId to mode) }
        scope.launch {
            store.edit { prefs ->
                val updated = decodeModes(prefs[modesKey]).toMutableMap()
                if (mode == AgentMode.AUTO) {
                    updated.remove(conversationId)
                } else {
                    updated[conversationId] = mode
                }
                val encoded = updated.entries.associate { (k, v) -> k.toString() to v.id }
                prefs[modesKey] = json.encodeToString(encoded)
            }
        }
    }

    private fun decodeModes(raw: String?): Map<Uuid, AgentMode> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val rawMap = json.decodeFromString<Map<String, String>>(raw)
            buildMap {
                rawMap.forEach { (idStr, modeId) ->
                    val uuid = runCatching { Uuid.parse(idStr) }.getOrNull() ?: return@forEach
                    val mode = AgentMode.fromId(modeId) ?: return@forEach
                    put(uuid, mode)
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun findByTrigger(trigger: String): AgentAction? =
        _actions.value.firstOrNull { it.enabled && it.matchesExactTrigger(trigger) }

    fun findById(id: String): AgentAction? =
        _actions.value.firstOrNull { it.id == id }

    suspend fun saveAction(action: AgentAction) {
        val cleanedTrigger = action.trigger
            .trim()
            .removePrefix("/")
            .lowercase()
            .replace(Regex("[^a-z0-9_-]"), "-")
            .trim('-')
            .ifEmpty { "action" }
        val normalized = action.copy(
            trigger = cleanedTrigger,
            description = action.description.trim(),
            promptTemplate = action.promptTemplate.trim(),
        )
        store.edit { prefs ->
            val current = decodePayload(prefs[payloadKey])
            val updated = if (normalized.isBuiltIn || normalized.id in BuiltInActions.byId) {
                current.copy(
                    builtInOverrides = current.builtInOverrides + (normalized.id to normalized.copy(isBuiltIn = true))
                )
            } else {
                val existingIndex = current.customActions.indexOfFirst { it.id == normalized.id }
                val newList = if (existingIndex >= 0) {
                    current.customActions.toMutableList().apply { set(existingIndex, normalized.copy(isBuiltIn = false)) }
                } else {
                    current.customActions + normalized.copy(isBuiltIn = false)
                }
                current.copy(customActions = newList)
            }
            prefs[payloadKey] = json.encodeToString(updated)
        }
    }

    suspend fun deleteCustomAction(id: String) {
        store.edit { prefs ->
            val current = decodePayload(prefs[payloadKey])
            val updated = current.copy(
                customActions = current.customActions.filterNot { it.id == id }
            )
            prefs[payloadKey] = json.encodeToString(updated)
        }
    }

    suspend fun resetBuiltInAction(id: String) {
        store.edit { prefs ->
            val current = decodePayload(prefs[payloadKey])
            val updated = current.copy(
                builtInOverrides = current.builtInOverrides - id
            )
            prefs[payloadKey] = json.encodeToString(updated)
        }
    }

    fun expandActionPrompt(action: AgentAction, args: String): String {
        val trimmedArgs = args.trim()
        val template = action.promptTemplate.trim()
        if (template.isEmpty()) {
            return if (trimmedArgs.isNotEmpty()) "/${action.trigger} $trimmedArgs" else "/${action.trigger}"
        }
        return if (template.contains("{{args}}")) {
            template.replace("{{args}}", trimmedArgs.ifEmpty { "(none specified)" }).trim()
        } else if (trimmedArgs.isNotEmpty()) {
            "$template\n\n$trimmedArgs"
        } else {
            template
        }
    }

    fun expandSkillPrompt(skillName: String, skillBody: String?, args: String): String {
        val trimmedArgs = args.trim()
        return buildString {
            appendLine("Use the `$skillName` skill for this request.")
            if (!skillBody.isNullOrBlank()) {
                appendLine()
                appendLine("<skill name=\"$skillName\">")
                appendLine(skillBody.trim())
                appendLine("</skill>")
            }
            if (trimmedArgs.isNotEmpty()) {
                appendLine()
                append(trimmedArgs)
            }
        }.trim()
    }

    private fun decodePayload(raw: String?): StoredActionsPayload {
        if (raw.isNullOrBlank()) return StoredActionsPayload()
        return runCatching { json.decodeFromString<StoredActionsPayload>(raw) }
            .onFailure { Log.w(TAG, "Failed to decode stored actions payload; using defaults", it) }
            .getOrDefault(StoredActionsPayload())
    }

    private fun mergeActions(payload: StoredActionsPayload): List<AgentAction> {
        val builtIns = BuiltInActions.all.map { base ->
            val override = payload.builtInOverrides[base.id]
            override?.copy(isBuiltIn = true, kind = base.kind) ?: base
        }
        return builtIns + payload.customActions
    }
}
