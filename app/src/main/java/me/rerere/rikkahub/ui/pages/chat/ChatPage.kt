package me.rerere.rikkahub.ui.pages.chat

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.currentWindowDpSize
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dokar.sonner.ToastType
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.provider.BuiltInTools
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.ui.UIMessagePart
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Folder01
import me.rerere.hugeicons.stroke.LeftToRightListBullet
import me.rerere.hugeicons.stroke.Menu03
import me.rerere.hugeicons.stroke.MessageAdd01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.datastore.getCurrentChatModel
import me.rerere.rikkahub.data.datastore.getSelectedASRProvider
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.rikkahub.service.ChatError
import me.rerere.rikkahub.ui.components.ai.ChatAttachmentPickerActions
import me.rerere.rikkahub.data.actions.ActionKind
import me.rerere.rikkahub.data.actions.ActionRepository
import me.rerere.rikkahub.data.actions.AgentMode
import me.rerere.rikkahub.data.files.SkillManager
import me.rerere.rikkahub.data.actions.ArtifactKind
import me.rerere.rikkahub.data.actions.ArtifactRepository
import me.rerere.rikkahub.data.actions.ConversationArtifact
import me.rerere.rikkahub.data.actions.parseLoopSpecification
import me.rerere.rikkahub.ui.components.ai.ActiveGoalBanner
import me.rerere.rikkahub.ui.components.ai.ActiveLoopBanner
import me.rerere.rikkahub.ui.components.ai.ArtifactsVaultSheet
import me.rerere.rikkahub.ui.components.ai.BtwOverlayCard
import me.rerere.rikkahub.ui.components.ai.ChatInspectorDrawerOverlay
import me.rerere.rikkahub.ui.hooks.PendingChatMentionBus
import me.rerere.rikkahub.ui.components.ai.ChatInput
import me.rerere.rikkahub.ui.components.ai.ContextBreakdownDialog
import me.rerere.rikkahub.ui.components.ai.SwarmDashboardSheet
import me.rerere.rikkahub.ui.components.ai.SwarmLiveBanner
import me.rerere.rikkahub.ui.components.ai.FilesPicker
import me.rerere.rikkahub.ui.components.ai.SearchMode
import me.rerere.rikkahub.ui.components.ai.completion.WorkspaceCompletionProvider
import me.rerere.rikkahub.ui.components.ai.rememberChatAttachmentPickerActions
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.context.Navigator
import me.rerere.rikkahub.ui.hooks.ChatInputState
import me.rerere.rikkahub.utils.base64Decode
import me.rerere.rikkahub.utils.navigateToChatPage
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

@Composable
fun ChatPage(id: Uuid, text: String?, files: List<Uri>, nodeId: Uuid? = null) {
    val vm: ChatVM = koinViewModel(
        parameters = {
            parametersOf(id.toString())
        }
    )
    val filesManager: FilesManager = koinInject()
    val navController = LocalNavController.current
    val scope = rememberCoroutineScope()

    val setting by vm.settings.collectAsStateWithLifecycle()
    val conversation by vm.conversation.collectAsStateWithLifecycle()
    val loadingJob by vm.conversationJob.collectAsStateWithLifecycle()
    val processingStatus by vm.processingStatus.collectAsStateWithLifecycle()
    val currentChatModel by vm.currentChatModel.collectAsStateWithLifecycle()
    val enableWebSearch by vm.enableWebSearch.collectAsStateWithLifecycle()
    val errors by vm.errors.collectAsStateWithLifecycle()

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val softwareKeyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    // Handle back press when drawer is open
    BackHandler(enabled = drawerState.isOpen) {
        scope.launch {
            drawerState.close()
        }
    }

    // Clear input focus so popup transitions cannot reopen the keyboard.
    LaunchedEffect(drawerState.isOpen) {
        if (drawerState.isOpen) {
            focusManager.clearFocus(force = true)
            softwareKeyboardController?.hide()
        }
    }

    @Suppress("DEPRECATION")  // LocalWindowInfo replaces this in a future Compose bump
    val windowAdaptiveInfo = currentWindowDpSize()
    val isBigScreen =
        windowAdaptiveInfo.width > windowAdaptiveInfo.height && windowAdaptiveInfo.width >= 1100.dp

    // 进入大屏（永久抽屉）模式时重置抽屉状态为关闭，
    // 避免从横屏旋转回竖屏后，模态抽屉残留为打开状态且无法关闭（#1304）
    LaunchedEffect(isBigScreen) {
        if (isBigScreen && drawerState.isOpen) {
            drawerState.close()
        }
    }

    val startVoiceMode = rememberVoiceModeStarter(vm, setting)

    val inputState = vm.inputState

    // 初始化输入状态（处理传入的 files 和 text 参数）
    LaunchedEffect(files, text) {
        if (files.isNotEmpty()) {
            val localFiles = filesManager.createChatFilesByContents(files)
            val contentTypes = files.mapNotNull { file ->
                filesManager.getFileMimeType(file)
            }
            val parts = buildList {
                localFiles.forEachIndexed { index, file ->
                    val type = contentTypes.getOrNull(index)
                    if (type?.startsWith("image/") == true) {
                        add(UIMessagePart.Image(url = file.toString()))
                    } else if (type?.startsWith("video/") == true) {
                        add(UIMessagePart.Video(url = file.toString()))
                    } else if (type?.startsWith("audio/") == true) {
                        add(UIMessagePart.Audio(url = file.toString()))
                    }
                }
            }
            inputState.messageContent = parts
        }
        text?.base64Decode()?.let { decodedText ->
            if (decodedText.isNotEmpty()) {
                inputState.setMessageText(decodedText)
            }
        }
    }

    val chatListState = rememberLazyListState()
    LaunchedEffect(nodeId, conversation.messageNodes.size) {
        if (!vm.chatListInitialized && conversation.messageNodes.isNotEmpty()) {
            if (nodeId != null) {
                val index = conversation.messageNodes.indexOfFirst { it.id == nodeId }
                if (index >= 0) {
                    chatListState.scrollToItem(index)
                }
            } else {
                chatListState.requestScrollToItem(conversation.currentMessages.size + 5)
            }
            vm.chatListInitialized = true
        }
    }

    when {
        isBigScreen -> {
            PermanentNavigationDrawer(
                drawerContent = {
                    ChatDrawerContent(
                        navController = navController,
                        current = conversation,
                        vm = vm,
                        settings = setting
                    )
                }
            ) {
                ChatPageContent(
                    onStartVoiceMode = startVoiceMode,
                    inputState = inputState,
                    loadingJob = loadingJob,
                    processingStatus = processingStatus,
                    setting = setting,
                    conversation = conversation,
                    drawerState = drawerState,
                    navController = navController,
                    vm = vm,
                    chatListState = chatListState,
                    enableWebSearch = enableWebSearch,
                    currentChatModel = currentChatModel,
                    bigScreen = true,
                    errors = errors,
                    onDismissError = { vm.dismissError(it) },
                    onClearAllErrors = { vm.clearAllErrors() },
                )
            }
        }

        else -> {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ChatDrawerContent(
                        navController = navController,
                        current = conversation,
                        vm = vm,
                        settings = setting
                    )
                }
            ) {
                ChatPageContent(
                    onStartVoiceMode = startVoiceMode,
                    inputState = inputState,
                    loadingJob = loadingJob,
                    processingStatus = processingStatus,
                    setting = setting,
                    conversation = conversation,
                    drawerState = drawerState,
                    navController = navController,
                    vm = vm,
                    chatListState = chatListState,
                    enableWebSearch = enableWebSearch,
                    currentChatModel = currentChatModel,
                    bigScreen = false,
                    errors = errors,
                    onDismissError = { vm.dismissError(it) },
                    onClearAllErrors = { vm.clearAllErrors() },
                )
            }
            BackHandler(drawerState.isOpen) {
                scope.launch { drawerState.close() }
            }
        }
    }
}

@Composable
private fun ChatPageContent(
    onStartVoiceMode: () -> Unit,
    inputState: ChatInputState,
    loadingJob: Job?,
    processingStatus: String? = null,
    setting: Settings,
    bigScreen: Boolean,
    conversation: Conversation,
    drawerState: DrawerState,
    navController: Navigator,
    vm: ChatVM,
    chatListState: LazyListState,
    enableWebSearch: Boolean,
    currentChatModel: Model?,
    errors: List<ChatError>,
    onDismissError: (Uuid) -> Unit,
    onClearAllErrors: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val context = LocalContext.current
    val workspaceRepository: WorkspaceRepository = koinInject()
    var previewMode by rememberSaveable { mutableStateOf(false) }
    val hazeState = rememberHazeState()
    val assistant = setting.getCurrentAssistant()
    var showFilesSheet by remember { mutableStateOf(false) }
    val attachmentPickerActions = rememberChatAttachmentPickerActions(
        inputState = inputState,
        setting = setting,
        onAttachmentAdded = { showFilesSheet = false },
    )
    val allowAudioVideoAttachments =
        setting.getCurrentChatModel()?.findProvider(setting.providers) is ProviderSetting.Google

    val completionProviders = remember(assistant.workspaceId, conversation.workspaceCwd, workspaceRepository) {
        assistant.workspaceId?.let { workspaceId ->
            listOf(
                WorkspaceCompletionProvider(
                    workspaceId = workspaceId.toString(),
                    repository = workspaceRepository,
                    currentCwd = conversation.workspaceCwd,
                )
            )
        }.orEmpty()
    }

    TTSAutoPlay(vm = vm, setting = setting, conversation = conversation)
    val actionRepository: ActionRepository = koinInject()
    val artifactRepository: ArtifactRepository = koinInject()
    val artifacts by remember(conversation.id, artifactRepository) {
        artifactRepository.observeArtifacts(conversation.id)
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val agentMode by remember(conversation.id, actionRepository) {
        actionRepository.modeFlow(conversation.id)
    }.collectAsStateWithLifecycle(initialValue = AgentMode.AUTO)
    val goalState by vm.goalState.collectAsStateWithLifecycle()
    val loopState by vm.loopState.collectAsStateWithLifecycle()
    val swarmState by vm.swarmState.collectAsStateWithLifecycle()
    var showSwarmDashboard by remember { mutableStateOf(false) }
    var showInspectorPanel by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize()
    ) {
        AssistantBackground(setting = setting, modifier = Modifier.hazeSource(hazeState))
        Scaffold(
            topBar = {
                TopBar(
                    settings = setting,
                    conversation = conversation,
                    bigScreen = bigScreen,
                    drawerState = drawerState,
                    previewMode = previewMode,
                    onOpenInspector = { showInspectorPanel = true },
                    onNewChat = {
                        navigateToChatPage(navController)
                    },
                    onClickMenu = {
                        previewMode = !previewMode
                    },
                )
            },
            bottomBar = {
                val messageQueue by vm.messageQueue.collectAsStateWithLifecycle()
                val voiceState by vm.voiceSession.state.collectAsStateWithLifecycle()
                val skillManager: SkillManager = koinInject()
                val actions by actionRepository.actions.collectAsStateWithLifecycle()
                val installedSkills = remember(conversation.id) {
                    runCatching { skillManager.listSkills() }.getOrDefault(emptyList())
                }
                var showContextDialog by remember { mutableStateOf(false) }
                var showArtifactsSheet by remember { mutableStateOf(false) }
                var artifactsInitialFilter by remember { mutableStateOf<ArtifactKind?>(null) }
                var artifactsInitialItem by remember { mutableStateOf<ConversationArtifact?>(null) }
                var hideSwarmBanner by remember { mutableStateOf(false) }
                LaunchedEffect(swarmState?.id) {
                    if (swarmState != null) hideSwarmBanner = false
                }
                val pendingWorkspaceMention by PendingChatMentionBus.pendingMention.collectAsStateWithLifecycle()
                LaunchedEffect(pendingWorkspaceMention) {
                    val mention = PendingChatMentionBus.consume()
                    if (!mention.isNullOrBlank()) {
                        val existing = inputState.textContent.text.toString()
                        val spacer = if (existing.isEmpty() || existing.endsWith(" ") || existing.endsWith("\n")) "" else " "
                        inputState.appendText(spacer + mention)
                    }
                }
                val btwState by vm.btwState.collectAsStateWithLifecycle()

                // Auto-capture submitted plans into the Artifacts Vault
                LaunchedEffect(conversation.currentMessages) {
                    val existingIds = artifacts.map { it.id }.toSet()
                    conversation.currentMessages.forEach { msg ->
                        msg.parts.filterIsInstance<UIMessagePart.Tool>()
                            .filter { it.toolName == me.rerere.rikkahub.data.ai.tools.SUBMIT_PLAN_TOOL_NAME }
                            .forEach { planTool ->
                                val artifactId = "plan_${planTool.toolCallId}"
                                if (artifactId !in existingIds) {
                                    runCatching {
                                        val obj = kotlinx.serialization.json.Json.parseToJsonElement(planTool.input)
                                            as? kotlinx.serialization.json.JsonObject
                                        val title = (obj?.get("title") as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
                                        val summary = (obj?.get("summary") as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
                                        val md = (obj?.get("plan_markdown") as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
                                        if (title.isNotBlank() && md.isNotBlank()) {
                                            artifactRepository.saveArtifactAsync(
                                                ConversationArtifact(
                                                    id = artifactId,
                                                    conversationId = conversation.id.toString(),
                                                    title = title,
                                                    kind = ArtifactKind.PLAN,
                                                    summary = summary,
                                                    contentMarkdown = md,
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                    }
                }

                if (showContextDialog) {
                    ContextBreakdownDialog(
                        messages = conversation.currentMessages,
                        agentMode = agentMode,
                        onDismiss = { showContextDialog = false },
                    )
                }

                if (showArtifactsSheet) {
                    ArtifactsVaultSheet(
                        artifacts = artifacts,
                        initialFilter = artifactsInitialFilter,
                        initialArtifact = artifactsInitialItem,
                        onDeleteArtifact = { id ->
                            scope.launch { artifactRepository.deleteArtifact(id) }
                        },
                        onDismiss = {
                            showArtifactsSheet = false
                            artifactsInitialItem = null
                        },
                    )
                }

                if (showSwarmDashboard) {
                    swarmState?.let { activeSwarm ->
                        SwarmDashboardSheet(
                            state = activeSwarm,
                            onStopSwarm = { vm.stopSwarm() },
                            onOpenConfig = { navController.navigate(Screen.SettingSubAgents) },
                            onOpenWorkerChat = { workerConvId ->
                                showSwarmDashboard = false
                                navController.navigate(Screen.Chat(id = workerConvId))
                            },
                            onDismiss = { showSwarmDashboard = false },
                        )
                    }
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    SwarmLiveBanner(
                        state = if (hideSwarmBanner) null else swarmState,
                        onOpenBoard = { showSwarmDashboard = true },
                        onStopSwarm = { vm.stopSwarm() },
                        onHideBanner = { hideSwarmBanner = true },
                    )
                    ActiveGoalBanner(
                        state = goalState,
                        onClear = { vm.clearGoal() },
                    )
                    ActiveLoopBanner(
                        state = loopState,
                        onClear = { vm.clearLoop() },
                    )
                    androidx.compose.animation.AnimatedVisibility(
                        visible = btwState != null,
                        enter = androidx.compose.animation.slideInVertically(
                            animationSpec = androidx.compose.animation.core.spring(
                                dampingRatio = androidx.compose.animation.core.Spring.DampingRatioLowBouncy,
                                stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow,
                            )
                        ) { it / 3 } + androidx.compose.animation.fadeIn(),
                        exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut(),
                    ) {
                        btwState?.let { history ->
                            BtwOverlayCard(
                                history = history,
                                onSelectIndex = { vm.selectBtwIndex(it) },
                                onDismiss = { vm.dismissBtw() },
                                onPromoteToChat = { q, a ->
                                    vm.dismissBtw()
                                    vm.handleMessageSend(
                                        content = listOf(UIMessagePart.Text("(/btw) $q\n\nAnswer:\n$a")),
                                        answer = false,
                                    )
                                },
                            )
                        }
                    }

                ChatInput(
                    actions = actions,
                    skills = installedSkills,
                    agentMode = agentMode,
                    onSelectAgentMode = { mode ->
                        actionRepository.setMode(conversation.id, mode)
                    },
                    onInstantAction = { action ->
                        when (action.kind) {
                            ActionKind.CONTEXT -> showContextDialog = true
                            ActionKind.ARTIFACTS -> {
                                artifactsInitialFilter = null
                                artifactsInitialItem = null
                                showArtifactsSheet = true
                            }
                            else -> {}
                        }
                    },
                    onSubCommandExecute = { parentTrigger, subId ->
                        when (parentTrigger.lowercase()) {
                            "goal" -> when (subId) {
                                "clear" -> vm.clearGoal()
                                "status" -> {
                                    val g = goalState
                                    toaster.show(
                                        message = if (g != null) "Goal (${g.iteration}/${g.maxIterations}): ${g.goal}"
                                        else "No active goal in this chat.",
                                        type = ToastType.Normal,
                                    )
                                }
                            }
                            "loop" -> if (subId == "clear") vm.clearLoop()
                            "artifacts", "artifact" -> {
                                artifactsInitialFilter = if (subId == "all") null else ArtifactKind.fromWireValue(subId)
                                artifactsInitialItem = null
                                showArtifactsSheet = true
                            }
                            "plan" -> if (subId == "view") {
                                val latest = artifactRepository.latestPlan(conversation.id)
                                if (latest != null) {
                                    artifactsInitialFilter = ArtifactKind.PLAN
                                    artifactsInitialItem = latest
                                    showArtifactsSheet = true
                                } else {
                                    toaster.show("No saved plan in this chat yet.", type = ToastType.Normal)
                                }
                            }
                            "swarm", "teamwork" -> when (subId) {
                                "config" -> navController.navigate(Screen.SettingSubAgents)
                                "board" -> {
                                    if (swarmState != null) {
                                        showSwarmDashboard = true
                                    } else {
                                        toaster.show("No swarm in this chat yet. Run /swarm <task> to start one.", type = ToastType.Normal)
                                    }
                                }
                                "stop" -> {
                                    if (swarmState?.isLive == true) {
                                        vm.stopSwarm()
                                    } else {
                                        toaster.show("No active swarm running.", type = ToastType.Normal)
                                    }
                                }
                            }
                        }
                    },
                    onStartVoiceMode = onStartVoiceMode,
                    voiceState = voiceState,
                    onStopVoiceMode = vm.voiceSession::stop,
                    state = inputState,
                    messageQueue = messageQueue,
                    onRemoveQueuedMessage = vm::removeQueuedMessage,
                    onBeginEditQueuedMessage = vm::beginEditQueuedMessage,
                    onFinishEditQueuedMessage = vm::finishEditQueuedMessage,
                    onResumeMessageQueue = vm::resumeMessageQueue,
                    loading = loadingJob != null,
                    settings = setting,
                    hazeState = hazeState,
                    completionProviders = completionProviders,
                    onCancelClick = {
                        vm.stopGeneration()
                    },
                    enableSearch = enableWebSearch,
                    onUpdateSearchMode = { mode ->
                        val current = setting.getCurrentAssistant()
                        val model = setting.getCurrentChatModel()
                        vm.updateSettings(
                            setting.copy(
                                assistants = setting.assistants.map { assistant ->
                                    if (assistant.id == current.id) {
                                        assistant.copy(enableWebSearch = mode == SearchMode.LOCAL)
                                    } else {
                                        assistant
                                    }
                                },
                                providers = if (model == null) {
                                    setting.providers
                                } else {
                                    setting.providers.map { provider ->
                                        provider.editModel(
                                            model.copy(
                                                tools = if (mode == SearchMode.BUILT_IN) {
                                                    model.tools + BuiltInTools.Search
                                                } else {
                                                    model.tools - BuiltInTools.Search
                                                }
                                            )
                                        )
                                    }
                                },
                            )
                        )
                    },
                    onSendClick = {
                        if (currentChatModel == null) {
                            toaster.show(
                                context.getString(R.string.chat_select_model_first),
                                type = ToastType.Error,
                            )
                            return@ChatInput
                        }
                        if (inputState.isEditing()) {
                            vm.handleMessageEdit(
                                parts = inputState.getContents(),
                                messageId = inputState.editingMessage!!,
                            )
                        } else {
                            val rawText = inputState.textContent.text.toString().trim()
                            val badges = inputState.selectedBadges
                            val attachments = inputState.messageContent
                            val resolvedParts: List<UIMessagePart>? = when {
                                badges.size == 1 && badges[0].isSkill -> {
                                    val badge = badges[0]
                                    val body = runCatching { skillManager.readSkillBody(badge.label) }.getOrNull()
                                    val expanded = actionRepository.expandSkillPrompt(badge.label, body, rawText)
                                    val meta = buildJsonObject {
                                        put("rikkahub.action", buildJsonObject {
                                            put("label", badge.label)
                                            put("icon_key", "skill")
                                            put("trigger", badge.trigger)
                                            put("user_text", rawText)
                                            put("is_skill", true)
                                        })
                                    }
                                    listOf(UIMessagePart.Text(expanded, meta)) + attachments
                                }
                                badges.size == 1 && !badges[0].isSkill -> {
                                    val badge = badges[0]
                                    val action = badge.actionId?.let(actionRepository::findById)
                                        ?: actionRepository.findByTrigger(badge.trigger)
                                    if (action != null) {
                                        when (action.kind) {
                                            ActionKind.CONTEXT -> {
                                                showContextDialog = true
                                                null
                                            }
                                            ActionKind.BTW -> {
                                                if (rawText.isNotBlank()) vm.askBtw(rawText)
                                                null
                                            }
                                            ActionKind.ARTIFACTS -> {
                                                showInspectorPanel = true
                                                null
                                            }
                                            ActionKind.GOAL -> {
                                                if (rawText.equals("clear", ignoreCase = true)) {
                                                    vm.clearGoal()
                                                } else if (rawText.isNotBlank()) {
                                                    vm.startGoal(rawText)
                                                }
                                                null
                                            }
                                            ActionKind.LOOP -> {
                                                if (rawText.equals("clear", ignoreCase = true)) {
                                                    vm.clearLoop()
                                                } else {
                                                    val parsed = parseLoopSpecification(rawText)
                                                    if (parsed != null) {
                                                        vm.startLoop(parsed.first, parsed.second, parsed.third)
                                                    } else {
                                                        toaster.show("Use format: 5m check build status", type = ToastType.Error)
                                                    }
                                                }
                                                null
                                            }
                                            ActionKind.COMPACT -> {
                                                vm.compactNow(rawText.takeIf { it.isNotBlank() })
                                                null
                                            }
                                            ActionKind.SWARM -> {
                                                when {
                                                    rawText.equals("board", true) || rawText.equals("dashboard", true) -> {
                                                        if (swarmState != null) showSwarmDashboard = true
                                                    }
                                                    rawText.equals("config", true) || rawText.equals("models", true) -> {
                                                        navController.navigate(Screen.SettingSubAgents)
                                                    }
                                                    rawText.equals("stop", true) -> vm.stopSwarm()
                                                    rawText.isNotBlank() -> vm.startSwarm(rawText.removePrefix("run ").trim())
                                                }
                                                null
                                            }
                                            else -> {
                                                action.targetMode?.let { AgentMode.fromId(it) }?.let {
                                                    actionRepository.setMode(conversation.id, it)
                                                }
                                                val expanded = actionRepository.expandActionPrompt(action, rawText)
                                                val meta = buildJsonObject {
                                                    put("rikkahub.action", buildJsonObject {
                                                        put("label", action.trigger)
                                                        put("icon_key", action.iconKey)
                                                        put("trigger", action.trigger)
                                                        put("user_text", rawText)
                                                        put("is_skill", false)
                                                    })
                                                }
                                                listOf(UIMessagePart.Text(expanded, meta)) + attachments
                                            }
                                        }
                                    } else {
                                        inputState.getContents()
                                    }
                                }
                                badges.isNotEmpty() -> {
                                    // Combine multiple stacked skills & prompt actions cleanly in one turn
                                    val expandedBlocks = badges.mapNotNull { b ->
                                        if (b.isSkill) {
                                            val body = runCatching { skillManager.readSkillBody(b.label) }.getOrNull()
                                            actionRepository.expandSkillPrompt(b.label, body, "")
                                        } else {
                                            val act = b.actionId?.let(actionRepository::findById)
                                                ?: actionRepository.findByTrigger(b.trigger)
                                            act?.let {
                                                it.targetMode?.let { m -> AgentMode.fromId(m) }?.let { mode ->
                                                    actionRepository.setMode(conversation.id, mode)
                                                }
                                                actionRepository.expandActionPrompt(it, "")
                                            }
                                        }
                                    }
                                    val combinedPrompt = buildString {
                                        expandedBlocks.forEach { block ->
                                            appendLine(block.trim())
                                            appendLine()
                                        }
                                        if (rawText.isNotBlank()) {
                                            append(rawText)
                                        }
                                    }.trim()
                                    val labelCombined = badges.joinToString(" + ") { it.label }
                                    val firstBadge = badges.first()
                                    val meta = buildJsonObject {
                                        put("rikkahub.action", buildJsonObject {
                                            put("label", labelCombined)
                                            put("icon_key", firstBadge.iconKey)
                                            put("trigger", firstBadge.trigger)
                                            put("user_text", rawText)
                                            put("is_skill", badges.all { it.isSkill })
                                        })
                                    }
                                    listOf(UIMessagePart.Text(combinedPrompt, meta)) + attachments
                                }
                                rawText.startsWith("/") -> {
                                    val parts = rawText.substring(1).split(Regex("\\s+"), limit = 2)
                                    val cmd = parts.getOrNull(0).orEmpty()
                                    val arg = parts.getOrNull(1).orEmpty()
                                    val action = actionRepository.findByTrigger(cmd)
                                    when {
                                        action == null -> inputState.getContents()
                                        action.kind == ActionKind.CONTEXT -> {
                                            showContextDialog = true
                                            null
                                        }
                                        action.kind == ActionKind.MODE_PICKER -> {
                                            AgentMode.fromId(arg)?.let {
                                                actionRepository.setMode(conversation.id, it)
                                            }
                                            null
                                        }
                                        action.kind == ActionKind.BTW -> {
                                            if (arg.isNotBlank()) vm.askBtw(arg)
                                            null
                                        }
                                        action.kind == ActionKind.ARTIFACTS -> {
                                            artifactsInitialFilter = arg.takeIf { it.isNotBlank() && !it.equals("all", true) }
                                                ?.let(ArtifactKind::fromWireValue)
                                            artifactsInitialItem = null
                                            showArtifactsSheet = true
                                            null
                                        }
                                        action.kind == ActionKind.GOAL -> {
                                            when {
                                                arg.equals("clear", ignoreCase = true) -> vm.clearGoal()
                                                arg.isNotBlank() -> vm.startGoal(arg.removePrefix("set ").trim())
                                            }
                                            null
                                        }
                                        action.kind == ActionKind.LOOP -> {
                                            if (arg.equals("clear", ignoreCase = true)) {
                                                vm.clearLoop()
                                            } else {
                                                val parsed = parseLoopSpecification(arg.removePrefix("start ").trim())
                                                if (parsed != null) {
                                                    vm.startLoop(parsed.first, parsed.second, parsed.third)
                                                } else {
                                                    toaster.show("Use format: /loop 5m check build status", type = ToastType.Error)
                                                }
                                            }
                                            null
                                        }
                                        action.kind == ActionKind.COMPACT -> {
                                            vm.compactNow(arg.takeIf { it.isNotBlank() })
                                            null
                                        }
                                        action.kind == ActionKind.SWARM -> {
                                            when {
                                                arg.equals("board", true) || arg.equals("dashboard", true) -> {
                                                    if (swarmState != null) showSwarmDashboard = true
                                                }
                                                arg.equals("config", true) || arg.equals("models", true) -> {
                                                    navController.navigate(Screen.SettingSubAgents)
                                                }
                                                arg.equals("stop", true) -> vm.stopSwarm()
                                                arg.isNotBlank() -> vm.startSwarm(arg.removePrefix("run ").trim())
                                            }
                                            null
                                        }
                                        else -> {
                                            action.targetMode?.let { AgentMode.fromId(it) }?.let {
                                                actionRepository.setMode(conversation.id, it)
                                            }
                                            val expanded = actionRepository.expandActionPrompt(action, arg)
                                            val meta = buildJsonObject {
                                                put("rikkahub.action", buildJsonObject {
                                                    put("label", action.trigger)
                                                    put("icon_key", action.iconKey)
                                                    put("trigger", action.trigger)
                                                    put("user_text", arg)
                                                    put("is_skill", false)
                                                })
                                            }
                                            listOf(UIMessagePart.Text(expanded, meta)) + attachments
                                        }
                                    }
                                }
                                else -> inputState.getContents()
                            }
                            if (resolvedParts != null) {
                                vm.handleMessageSend(resolvedParts)
                                scope.launch {
                                    delay(100.milliseconds)
                                    chatListState.requestScrollToItem(conversation.currentMessages.size + 5)
                                }
                            }
                        }
                        inputState.clearInput()
                    },
                    onLongSendClick = {
                        if (inputState.isEditing()) {
                            vm.handleMessageEdit(
                                parts = inputState.getContents(),
                                messageId = inputState.editingMessage!!,
                            )
                        } else {
                            vm.handleMessageSend(content = inputState.getContents(), answer = false)
                            scope.launch {
                                chatListState.requestScrollToItem(conversation.currentMessages.size + 5)
                            }
                        }
                        inputState.clearInput()
                    },
                    onUpdateChatModel = {
                        vm.setChatModel(assistant = setting.getCurrentAssistant(), model = it)
                    },
                    onUpdateAssistant = {
                        vm.updateSettings(
                            setting.copy(
                                assistants = setting.assistants.map { assistant ->
                                    if (assistant.id == it.id) {
                                        it
                                    } else {
                                        assistant
                                    }
                                }
                            )
                        )
                    },
                    onUpdateSearchService = { index ->
                        vm.updateSettings(
                            setting.copy(
                                searchServiceSelected = index
                            )
                        )
                    },
                    onMoreClick = {
                        showFilesSheet = true
                    },
                )
                }
            },
            containerColor = Color.Transparent,
        ) { innerPadding ->
            ChatList(
                innerPadding = innerPadding,
                conversation = conversation,
                state = chatListState,
                loading = loadingJob != null,
                processingStatus = processingStatus,
                previewMode = previewMode,
                settings = setting,
                hazeState = hazeState,
                errors = errors,
                onDismissError = onDismissError,
                onClearAllErrors = onClearAllErrors,
                onRegenerate = {
                    vm.regenerateAtMessage(it)
                },
                onEdit = {
                    inputState.editingMessage = it.id
                    inputState.setContents(it.parts)
                },
                onForkMessage = {
                    scope.launch {
                        val fork = vm.forkMessage(message = it)
                        navigateToChatPage(navController, chatId = fork.id)
                    }
                },
                onDelete = {
                    if (loadingJob != null) {
                        vm.showDeleteBlockedWhileGeneratingError()
                    } else {
                        vm.deleteMessage(it)
                    }
                },
                onUpdateMessage = { newNode ->
                    vm.updateConversation(
                        conversation.copy(
                            messageNodes = conversation.messageNodes.map { node ->
                                if (node.id == newNode.id) {
                                    newNode
                                } else {
                                    node
                                }
                            }
                        ))
                    vm.saveConversationAsync()
                },
                onClickSuggestion = { suggestion ->
                    inputState.editingMessage = null
                    inputState.setMessageText(suggestion)
                },
                onTranslate = { message, locale ->
                    vm.translateMessage(message, locale)
                },
                onClearTranslation = { message ->
                    vm.clearTranslationField(message.id)
                },
                onJumpToMessage = { index ->
                    previewMode = false
                    scope.launch {
                        chatListState.requestScrollToItem(index)
                    }
                },
                onToolApproval = { toolCallId, approved, reason, scope, toolName ->
                    vm.handleToolApproval(toolCallId, approved, reason, scope, toolName)
                },
                onToolAnswer = { toolCallId, answer ->
                    if (answer.contains("\"switch_to_build\":true")) {
                        runCatching {
                            org.koin.java.KoinJavaComponent.getKoin()
                                .get<ActionRepository>()
                                .setMode(conversation.id, AgentMode.BUILD)
                        }
                    }
                    vm.handleToolAnswer(toolCallId, answer)
                },
                onRerunTool = { toolCallId ->
                    vm.rerunTool(toolCallId)
                },
                onToggleFavorite = { node ->
                    vm.toggleMessageFavorite(node)
                },
                onConversationSystemPromptChange = { newPrompt ->
                    vm.updateConversation(conversation.copy(customSystemPrompt = newPrompt))
                    vm.saveConversationAsync()
                },
            )
        }

        if (showFilesSheet) {
            ChatFilesPickerSheet(
                inputState = inputState,
                setting = setting,
                conversation = conversation,
                assistant = assistant,
                vm = vm,
                attachmentPickerActions = attachmentPickerActions,
                onStartVoiceMode = onStartVoiceMode,
                onDismiss = { showFilesSheet = false },
            )
        }

        ChatInspectorDrawerOverlay(
            visible = showInspectorPanel,
            workspaceId = assistant.workspaceId?.toString(),
            messages = conversation.currentMessages,
            artifacts = artifacts,
            agentMode = agentMode,
            goalState = goalState,
            loopState = loopState,
            swarmState = swarmState,
            onClearGoal = { vm.clearGoal() },
            onClearLoop = { vm.clearLoop() },
            onOpenSwarmBoard = { showSwarmDashboard = true },
            onStopSwarm = { vm.stopSwarm() },
            onOpenWorkerChat = { workerConvId ->
                navController.navigate(Screen.Chat(id = workerConvId))
            },
            onMentionPathInChat = { mentionText ->
                val existing = inputState.textContent.text.toString()
                val spacer = if (existing.isEmpty() || existing.endsWith(" ") || existing.endsWith("\n")) "" else " "
                inputState.appendText(spacer + mentionText)
            },
            onDismiss = { showInspectorPanel = false },
        )
    }
}

@Composable
private fun ChatFilesPickerSheet(
    inputState: ChatInputState,
    setting: Settings,
    conversation: Conversation,
    assistant: Assistant,
    vm: ChatVM,
    attachmentPickerActions: ChatAttachmentPickerActions,
    onStartVoiceMode: () -> Unit,
    onDismiss: () -> Unit,
) {
    val voiceState by vm.voiceSession.state.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var showInjectionSheet by remember { mutableStateOf(false) }
    var showCompressDialog by remember { mutableStateOf(false) }

    fun dismissAll() {
        showInjectionSheet = false
        showCompressDialog = false
        onDismiss()
    }

    val filesSheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    ModalBottomSheet(
        sheetState = filesSheetState,
        onDismissRequest = { dismissAll() },
    ) {
        FilesPicker(
            conversation = conversation,
            state = inputState,
            assistant = assistant,
            mcpManager = vm.mcpManager,
            onCompressContext = { additionalPrompt, targetTokens, keepRecentMessages ->
                vm.handleCompressContext(additionalPrompt, targetTokens, keepRecentMessages)
            },
            onUpdateAssistant = {
                vm.updateSettings(
                    setting.copy(
                        assistants = setting.assistants.map { assistant ->
                            if (assistant.id == it.id) {
                                it
                            } else {
                                assistant
                            }
                        }
                    )
                )
            },
            onUpdateConversation = {
                vm.updateConversation(it)
                vm.saveConversationAsync()
            },
            showInjectionSheet = showInjectionSheet,
            onShowInjectionSheetChange = { showInjectionSheet = it },
            showCompressDialog = showCompressDialog,
            onShowCompressDialogChange = { showCompressDialog = it },
            onDismiss = { dismissAll() },
            onTakePic = attachmentPickerActions.onTakePicture,
            onPickImage = attachmentPickerActions.onPickImage,
            onPickVideo = attachmentPickerActions.onPickVideo,
            onPickAudio = attachmentPickerActions.onPickAudio,
            onPickFile = attachmentPickerActions.onPickFile,
            onStartVoiceMode = if (
                setting.getSelectedASRProvider()?.supportsServerVadVoiceMode == true &&
                voiceState.phase == VoicePhase.Off
            ) {
                {
                    dismissAll()
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                    onStartVoiceMode()
                }
            } else null,
        )
    }
}

@Composable
private fun TopBar(
    settings: Settings,
    conversation: Conversation,
    drawerState: DrawerState,
    bigScreen: Boolean,
    previewMode: Boolean,
    onOpenInspector: () -> Unit = {},
    onClickMenu: () -> Unit,
    onNewChat: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    // 与抽屉的 Rename 菜单项共享同一个重命名对话框状态，见 ChatDrawerVM.conversationToRename
    val activity = LocalContext.current as ComponentActivity
    val drawerVm: ChatDrawerVM = koinViewModel(viewModelStoreOwner = activity)

    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        navigationIcon = {
            if (!bigScreen) {
                IconButton(
                    onClick = {
                        scope.launch { drawerState.open() }
                    }
                ) {
                    Icon(HugeIcons.Menu03, stringResource(R.string.menu))
                }
            }
        },
        title = {
            val editTitleWarning = stringResource(R.string.chat_page_edit_title_warning)
            Surface(
                onClick = {
                    if (conversation.messageNodes.isNotEmpty()) {
                        drawerVm.requestRenameConversation(conversation)
                    } else {
                        toaster.show(editTitleWarning, type = ToastType.Warning)
                    }
                },
                color = Color.Transparent,
            ) {
                Column {
                    val assistant = settings.getCurrentAssistant()
                    val model = settings.getCurrentChatModel()
                    val provider = model?.findProvider(providers = settings.providers, checkOverwrite = false)
                    Text(
                        text = conversation.title.ifBlank { stringResource(R.string.chat_page_new_chat) },
                        maxLines = 1,
                        style = MaterialTheme.typography.bodyMedium,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (model != null && provider != null) {
                        Text(
                            text = "${assistant.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) }} / ${model.displayName} (${provider.name})",
                            overflow = TextOverflow.Ellipsis,
                            maxLines = 1,
                            color = LocalContentColor.current.copy(0.65f),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.sp,
                            )
                        )
                    }
                }
            }
        },
        actions = {
            IconButton(
                onClick = {
                    onOpenInspector()
                }
            ) {
                Icon(HugeIcons.Folder01, stringResource(R.string.chat_inspector_title))
            }

            IconButton(
                onClick = {
                    onClickMenu()
                }
            ) {
                Icon(if (previewMode) HugeIcons.Cancel01 else HugeIcons.LeftToRightListBullet, stringResource(R.string.accessibility_chat_options))
            }

            IconButton(
                onClick = {
                    onNewChat()
                }
            ) {
                Icon(HugeIcons.MessageAdd01, stringResource(R.string.chat_page_new_message))
            }
        },
    )
}
