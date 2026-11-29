package me.rerere.rikkahub.ui.pages.extensions.workspace

import android.content.Context
import android.util.Log
import com.termux.terminal.TerminalSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.service.TerminalWakeLockService
import java.util.concurrent.atomic.AtomicLong

/**
 * Owns workspace terminal sessions independently from the terminal page lifecycle.
 *
 * A page only attaches a [com.termux.view.TerminalView] to the selected tab. Navigating away
 * therefore keeps every shell and its screen buffer alive; a session is finished only when its
 * tab is explicitly closed (or the shell exits by itself).
 */
class WorkspaceTerminalSessionManager internal constructor(
    context: Context,
    private val appScope: AppScope,
) {
    private val appContext = context.applicationContext
    private val workspaceStates = MutableStateFlow<Map<String, WorkspaceTerminalTabsState>>(emptyMap())
    private val nextTabId = AtomicLong(1)
    private val creationJobs = mutableMapOf<String, Job>()

    private val _lockedTabIds = MutableStateFlow<Set<Long>>(emptySet())
    val lockedTabIds: StateFlow<Set<Long>> = _lockedTabIds.asStateFlow()

    val isWakeLockHeld: StateFlow<Boolean>
        get() = TerminalWakeLockService.isHeld

    fun totalOpenSessionCount(): Int =
        workspaceStates.value.values.sumOf { it.tabs.size }

    fun isTabLocked(tabId: Long?): Boolean =
        tabId != null && tabId in _lockedTabIds.value

    fun setWakeLockEnabledForTab(tabId: Long, enabled: Boolean): Boolean {
        _lockedTabIds.update { current ->
            if (enabled) current + tabId else current - tabId
        }
        syncWakeLockWithSessions()
        return isTabLocked(tabId)
    }

    fun toggleWakeLockForTab(tabId: Long): Boolean =
        setWakeLockEnabledForTab(tabId, !isTabLocked(tabId))

    fun setWakeLockEnabled(enabled: Boolean): Boolean {
        if (!enabled) {
            _lockedTabIds.value = emptySet()
            TerminalWakeLockService.stop(appContext)
            return false
        }
        val allOpenIds = workspaceStates.value.values.flatMap { it.tabs }.map { it.id }.toSet()
        _lockedTabIds.value = allOpenIds
        return if (allOpenIds.isNotEmpty()) {
            TerminalWakeLockService.start(appContext, allOpenIds.size)
        } else {
            TerminalWakeLockService.start(appContext, 1)
        }
    }

    fun toggleWakeLock(): Boolean = setWakeLockEnabled(!isWakeLockHeld.value)

    private fun syncWakeLockWithSessions() {
        val openIds = workspaceStates.value.values.flatMap { it.tabs }.map { it.id }.toSet()
        val prunedLocked = _lockedTabIds.value.intersect(openIds)
        if (prunedLocked != _lockedTabIds.value) {
            _lockedTabIds.value = prunedLocked
        }
        if (prunedLocked.isEmpty()) {
            if (TerminalWakeLockService.isHeld.value) {
                TerminalWakeLockService.stop(appContext)
            }
        } else {
            if (!TerminalWakeLockService.isHeld.value) {
                TerminalWakeLockService.start(appContext, prunedLocked.size)
            } else {
                TerminalWakeLockService.updateSessionCount(appContext, prunedLocked.size)
            }
        }
    }

    internal fun observeWorkspace(root: String): Flow<WorkspaceTerminalTabsState> =
        workspaceStates
            .map { states -> states[root] ?: WorkspaceTerminalTabsState() }
            .distinctUntilChanged()

    internal fun ensureSession(root: String, shellCompatibilityMode: Boolean) {
        launchCreateTab(root = root, onlyIfEmpty = true, shellCompatibilityMode = shellCompatibilityMode)
    }

    internal fun createTab(root: String, shellCompatibilityMode: Boolean) {
        launchCreateTab(root = root, onlyIfEmpty = false, shellCompatibilityMode = shellCompatibilityMode)
    }

    internal fun selectTab(root: String, tabId: Long) {
        updateState(root) { state ->
            if (state.tabs.none { it.id == tabId }) state else state.copy(selectedTabId = tabId)
        }
    }

    internal fun closeTab(root: String, tabId: Long) {
        var closedTab: WorkspaceTerminalTab? = null
        updateState(root) { state ->
            val closedIndex = state.tabs.indexOfFirst { it.id == tabId }
            if (closedIndex < 0) return@updateState state

            closedTab = state.tabs[closedIndex]
            val remainingTabs = state.tabs.filterNot { it.id == tabId }
            val selectedTabId = if (state.selectedTabId == tabId) {
                remainingTabs.getOrNull(closedIndex)?.id
                    ?: remainingTabs.getOrNull(closedIndex - 1)?.id
            } else {
                state.selectedTabId
            }
            state.copy(
                tabs = remainingTabs,
                selectedTabId = selectedTabId,
            )
        }

        // Remove it from observable state before finishing so the finish callback cannot put it
        // back into the UI while the selected TerminalView is being disposed.
        closedTab?.let { tab ->
            tab.client.terminalView = null
            tab.session.finishIfRunning()
        }
        syncWakeLockWithSessions()
    }

    /**
     * Stops all sessions owned by [root] before its rootfs is replaced or the workspace is deleted.
     */
    internal suspend fun closeWorkspace(root: String) = withContext(Dispatchers.Main.immediate) {
        // Wait for rootfs preparation to leave its IO section before callers delete or replace the
        // same files. CancellationException is deliberately rethrown by createTab().
        creationJobs[root]?.cancelAndJoin()

        val state = workspaceStates.getAndUpdate { states -> states - root }[root]
            ?: return@withContext
        state.tabs.forEach { tab ->
            tab.client.terminalView = null
            tab.session.finishIfRunning()
        }
        syncWakeLockWithSessions()
    }

    private fun launchCreateTab(root: String, onlyIfEmpty: Boolean, shellCompatibilityMode: Boolean) {
        if (root in creationJobs) return

        lateinit var job: Job
        job = appScope.launch(start = CoroutineStart.LAZY) {
            try {
                createTab(root = root, onlyIfEmpty = onlyIfEmpty, shellCompatibilityMode = shellCompatibilityMode)
            } finally {
                creationJobs.remove(root, job)
            }
        }
        creationJobs[root] = job
        job.start()
    }

    private suspend fun createTab(root: String, onlyIfEmpty: Boolean, shellCompatibilityMode: Boolean) = withContext(Dispatchers.Main.immediate) {
        val initialState = currentState(root)
        if (initialState.isCreating || (onlyIfEmpty && initialState.tabs.isNotEmpty())) {
            return@withContext
        }
        updateState(root) { it.copy(isCreating = true) }

        val prepared = if (initialState.readiness == WorkspaceTerminalReadiness.Ready) {
            true
        } else {
            try {
                withContext(Dispatchers.IO) {
                    if (!workspaceRootfsReady(appContext, root)) {
                        false
                    } else {
                        prepareWorkspaceTerminalSession(appContext, root)
                        true
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                Log.e(TAG, "Failed to prepare terminal for workspace $root", error)
                false
            }
        }

        if (!prepared) {
            updateState(root) {
                it.copy(
                    readiness = WorkspaceTerminalReadiness.NotInstalled,
                    isCreating = false,
                )
            }
            return@withContext
        }

        val tabId = nextTabId.getAndIncrement()
        val tabNumber = currentState(root).nextTabNumber
        val client = WorkspaceTerminalSessionClient(
            context = appContext,
            onTitleUpdated = { title -> updateTitle(root, tabId, title) },
            onFinished = { markFinished(root = root, tabId = tabId) },
        )
        val session = runCatching {
            createWorkspaceTerminalSession(
                context = appContext,
                root = root,
                client = client,
                shellCompatibilityMode = shellCompatibilityMode,
            )
        }.onFailure { error ->
            Log.e(TAG, "Failed to create terminal for workspace $root", error)
        }.getOrNull()

        if (session == null) {
            updateState(root) { it.copy(isCreating = false) }
            return@withContext
        }

        val tab = WorkspaceTerminalTab(
            id = tabId,
            number = tabNumber,
            session = session,
            client = client,
        )
        updateState(root) { state ->
            state.copy(
                tabs = state.tabs + tab,
                selectedTabId = tab.id,
                readiness = WorkspaceTerminalReadiness.Ready,
                isCreating = false,
                nextTabNumber = tabNumber + 1,
            )
        }
        syncWakeLockWithSessions()
    }

    // --- Agent-facing live PTY session inspection & control --------------------------------

    fun listSessions(root: String): List<TerminalSessionSummary> {
        val state = currentState(root)
        return state.tabs.map { tab -> tab.toSummary(selectedTabId = state.selectedTabId) }
    }

    fun readSessionTranscript(
        root: String,
        tabId: Long? = null,
        tailLines: Int = 80,
    ): Result<TerminalTranscriptSnapshot> = runCatching {
        val state = currentState(root)
        val tab = resolveTab(state, tabId)
            ?: error(
                if (tabId != null) "Terminal tab $tabId not found in this workspace."
                else "No open terminal tabs in this workspace. Create one with workspace_terminal_create first."
            )
        val boundedTail = tailLines.coerceIn(1, 500)
        val emulator = tab.session.emulator
        if (emulator == null) {
            return@runCatching TerminalTranscriptSnapshot(
                session = tab.toSummary(state.selectedTabId),
                lines = emptyList(),
                totalLines = 0,
                truncated = false,
            )
        }
        val screen = emulator.getScreen()
        val columns = emulator.mColumns
        val rows = emulator.mRows
        val minRow = -screen.activeTranscriptRows
        val maxRow = rows - 1
        val rawLines = ArrayList<String>((maxRow - minRow + 1).coerceAtLeast(0))
        for (r in minRow..maxRow) {
            val line = runCatching { screen.getSelectedText(0, r, columns - 1, r) }.getOrDefault("")
            rawLines.add(line.trimEnd())
        }
        // Drop trailing blank screen rows below the cursor
        while (rawLines.isNotEmpty() && rawLines.last().isEmpty()) {
            rawLines.removeAt(rawLines.lastIndex)
        }
        val total = rawLines.size
        val slice = if (total > boundedTail) rawLines.takeLast(boundedTail) else rawLines
        TerminalTranscriptSnapshot(
            session = tab.toSummary(state.selectedTabId),
            lines = slice,
            totalLines = total,
            truncated = total > boundedTail,
        )
    }

    fun sendToSession(
        root: String,
        tabId: Long? = null,
        input: String? = null,
        pressEnter: Boolean = true,
        specialKey: String? = null,
    ): Result<TerminalSessionSummary> = runCatching {
        val state = currentState(root)
        val tab = resolveTab(state, tabId)
            ?: error(
                if (tabId != null) "Terminal tab $tabId not found in this workspace."
                else "No open terminal tabs in this workspace. Create one with workspace_terminal_create first."
            )
        require(!tab.finished && tab.session.isRunning) {
            "Terminal tab ${tab.id} has already exited."
        }
        if (tab.session.emulator == null) {
            tab.session.updateSize(DEFAULT_HEADLESS_COLS, DEFAULT_HEADLESS_ROWS)
        }
        val keySequence = when (specialKey?.trim()?.lowercase()) {
            null, "" -> null
            "ctrl_c", "ctrl-c", "sigint" -> ""
            "ctrl_d", "ctrl-d", "eof" -> ""
            "ctrl_z", "ctrl-z", "sigtstp" -> ""
            "ctrl_l", "ctrl-l" -> ""
            "enter", "return" -> "\n"
            "tab" -> "	"
            "esc", "escape" -> ""
            "up" -> "[A"
            "down" -> "[B"
            "right" -> "[C"
            "left" -> "[D"
            else -> error("Unsupported special_key: '$specialKey'. Supported: ctrl_c, ctrl_d, ctrl_z, ctrl_l, enter, tab, esc, up, down, left, right.")
        }
        val payload = buildString {
            if (!input.isNullOrEmpty()) {
                append(input)
                if (pressEnter) append("\n")
            }
            if (keySequence != null) {
                append(keySequence)
            }
        }
        require(payload.isNotEmpty()) { "Provide either input text or special_key." }
        val bytes = payload.toByteArray()
        tab.session.write(bytes, 0, bytes.size)
        tab.toSummary(state.selectedTabId)
    }

    suspend fun createSessionForAgent(
        root: String,
        shellCompatibilityMode: Boolean,
        initialCommand: String? = null,
    ): Result<TerminalSessionSummary> = runCatching {
        withContext(Dispatchers.Main.immediate) {
            creationJobs[root]?.join()
            val beforeIds = currentState(root).tabs.map { it.id }.toSet()
            createTab(root = root, onlyIfEmpty = false, shellCompatibilityMode = shellCompatibilityMode)
            val afterState = currentState(root)
            val newTab = afterState.tabs.lastOrNull { it.id !in beforeIds }
                ?: error("Failed to create terminal session (workspace rootfs may not be ready).")
            if (newTab.session.emulator == null) {
                newTab.session.updateSize(DEFAULT_HEADLESS_COLS, DEFAULT_HEADLESS_ROWS)
            }
            val cmd = initialCommand?.trim()?.takeIf { it.isNotEmpty() }
            if (cmd != null) {
                val bytes = "$cmd\n".toByteArray()
                newTab.session.write(bytes, 0, bytes.size)
            }
            newTab.toSummary(afterState.selectedTabId)
        }
    }

    fun closeSessionForAgent(root: String, tabId: Long): Boolean {
        val exists = currentState(root).tabs.any { it.id == tabId }
        if (!exists) return false
        closeTab(root, tabId)
        return true
    }

    private fun resolveTab(state: WorkspaceTerminalTabsState, tabId: Long?): WorkspaceTerminalTab? {
        if (tabId != null) return state.tabs.firstOrNull { it.id == tabId }
        return state.tabs.firstOrNull { it.id == state.selectedTabId } ?: state.tabs.firstOrNull()
    }

    private fun WorkspaceTerminalTab.toSummary(selectedTabId: Long?): TerminalSessionSummary =
        TerminalSessionSummary(
            tabId = id,
            tabNumber = number,
            title = title ?: "Tab $number",
            running = !finished && session.isRunning,
            finished = finished,
            selected = id == selectedTabId,
            pid = runCatching { session.pid }.getOrDefault(-1),
        )

    private fun updateTitle(root: String, tabId: Long, title: String?) {
        val normalizedTitle = title?.trim()?.takeIf { it.isNotEmpty() }
        workspaceStates.update { states ->
            val state = states[root] ?: return@update states
            if (state.tabs.none { it.id == tabId }) return@update states

            states + (root to state.copy(
                tabs = state.tabs.map { tab ->
                    if (tab.id == tabId) tab.copy(title = normalizedTitle) else tab
                },
            ))
        }
    }

    private fun markFinished(root: String, tabId: Long) {
        workspaceStates.update { states ->
            val state = states[root] ?: return@update states
            if (state.tabs.none { it.id == tabId }) return@update states

            states + (root to state.copy(
                tabs = state.tabs.map { tab ->
                    if (tab.id == tabId) tab.copy(finished = true) else tab
                },
            ))
        }
    }

    private fun currentState(root: String): WorkspaceTerminalTabsState =
        workspaceStates.value[root] ?: WorkspaceTerminalTabsState()

    private inline fun updateState(
        root: String,
        transform: (WorkspaceTerminalTabsState) -> WorkspaceTerminalTabsState,
    ) {
        workspaceStates.update { states ->
            states + (root to transform(states[root] ?: WorkspaceTerminalTabsState()))
        }
    }

    private companion object {
        const val TAG = "WorkspaceTerminalManager"
        const val DEFAULT_HEADLESS_COLS = 100
        const val DEFAULT_HEADLESS_ROWS = 32
    }
}

data class TerminalSessionSummary(
    val tabId: Long,
    val tabNumber: Int,
    val title: String,
    val running: Boolean,
    val finished: Boolean,
    val selected: Boolean,
    val pid: Int,
)

data class TerminalTranscriptSnapshot(
    val session: TerminalSessionSummary,
    val lines: List<String>,
    val totalLines: Int,
    val truncated: Boolean,
)

internal data class WorkspaceTerminalTabsState(
    val tabs: List<WorkspaceTerminalTab> = emptyList(),
    val selectedTabId: Long? = null,
    val readiness: WorkspaceTerminalReadiness = WorkspaceTerminalReadiness.Loading,
    val isCreating: Boolean = false,
    val nextTabNumber: Int = 1,
)

internal data class WorkspaceTerminalTab(
    val id: Long,
    val number: Int,
    val session: TerminalSession,
    val client: WorkspaceTerminalSessionClient,
    val title: String? = null,
    val finished: Boolean = false,
)

internal enum class WorkspaceTerminalReadiness {
    Loading,
    Ready,
    NotInstalled,
}
