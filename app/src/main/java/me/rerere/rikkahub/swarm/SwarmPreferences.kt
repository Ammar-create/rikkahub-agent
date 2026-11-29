package me.rerere.rikkahub.swarm

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

private val Context.swarmPrefsDataStore by preferencesDataStore(name = "swarm_prefs")

/**
 * Persists default model selections for `/swarm` roles (Orchestrator, Worker, Verifier),
 * configurable via Settings -> Agent & Automation -> Sub-Agents (or `/swarm config`).
 */
class SwarmPreferences(private val context: Context) {
    private val store = context.swarmPrefsDataStore
    private val orchestratorKey = stringPreferencesKey("swarm_orchestrator_model_id")
    private val workerKey = stringPreferencesKey("swarm_worker_model_id")
    private val verifierKey = stringPreferencesKey("swarm_verifier_model_id")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _config = MutableStateFlow(SwarmModelConfig())
    val config: StateFlow<SwarmModelConfig> = _config.asStateFlow()

    init {
        scope.launch {
            store.data
                .map { prefs ->
                    SwarmModelConfig(
                        orchestratorModelId = prefs[orchestratorKey]?.let { runCatching { Uuid.parse(it) }.getOrNull() },
                        workerModelId = prefs[workerKey]?.let { runCatching { Uuid.parse(it) }.getOrNull() },
                        verifierModelId = prefs[verifierKey]?.let { runCatching { Uuid.parse(it) }.getOrNull() },
                    )
                }
                .distinctUntilChanged()
                .collect { _config.value = it }
        }
    }

    suspend fun setOrchestratorModel(modelId: Uuid?) {
        store.edit { prefs ->
            if (modelId == null) prefs.remove(orchestratorKey)
            else prefs[orchestratorKey] = modelId.toString()
        }
    }

    suspend fun setWorkerModel(modelId: Uuid?) {
        store.edit { prefs ->
            if (modelId == null) prefs.remove(workerKey)
            else prefs[workerKey] = modelId.toString()
        }
    }

    suspend fun setVerifierModel(modelId: Uuid?) {
        store.edit { prefs ->
            if (modelId == null) prefs.remove(verifierKey)
            else prefs[verifierKey] = modelId.toString()
        }
    }
}
