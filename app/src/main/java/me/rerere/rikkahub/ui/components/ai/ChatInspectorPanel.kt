package me.rerere.rikkahub.ui.components.ai

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowLeft01
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.ArrowUp01
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Code
import me.rerere.hugeicons.stroke.Copy01
import me.rerere.hugeicons.stroke.File02
import me.rerere.hugeicons.stroke.FileEdit
import me.rerere.hugeicons.stroke.FileImport
import me.rerere.hugeicons.stroke.FileScript
import me.rerere.hugeicons.stroke.Folder01
import me.rerere.hugeicons.stroke.MessageAdd01
import me.rerere.hugeicons.stroke.Share08
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.actions.ActiveGoalState
import me.rerere.rikkahub.data.actions.ActiveLoopState
import me.rerere.rikkahub.data.actions.AgentMode
import me.rerere.rikkahub.data.actions.ConversationArtifact
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.rikkahub.swarm.SwarmMemberStatus
import me.rerere.rikkahub.swarm.SwarmRole
import me.rerere.rikkahub.swarm.SwarmSessionState
import me.rerere.rikkahub.ui.components.richtext.MarkdownBlock
import me.rerere.rikkahub.ui.pages.extensions.workspace.WorkspaceWebPreview
import me.rerere.rikkahub.ui.pages.extensions.workspace.splitMarkdownIntoLazyChunks
import me.rerere.rikkahub.ui.theme.JetbrainsMono
import me.rerere.rikkahub.utils.formatNumber
import me.rerere.rikkahub.utils.writeClipboardText
import me.rerere.workspace.WorkspaceStorageArea
import org.koin.compose.koinInject
import java.io.File

private enum class OutputFilter(val label: String) {
    ALL("All"),
    PLANS("Plans"),
    DOCS("Docs"),
    VISUALS("Visuals"),
    CODE("Code"),
}

private data class ChatFileOutput(
    val path: String,
    val fileName: String,
    val folder: String,
    val addedLines: Int,
    val removedLines: Int,
    val wordCount: Int?,
    val isNew: Boolean,
    val category: OutputFilter,
)

private sealed interface InspectorReaderItem {
    data class ArtifactItem(val artifact: ConversationArtifact) : InspectorReaderItem
    data class WorkspaceFileItem(val file: ChatFileOutput) : InspectorReaderItem
}

private fun classifyFileCategory(fileName: String): OutputFilter {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "md", "markdown", "txt", "rst" -> OutputFilter.DOCS
        "html", "htm", "svg", "png", "jpg", "jpeg", "webp", "gif" -> OutputFilter.VISUALS
        else -> OutputFilter.CODE
    }
}

private fun extractChatFileOutputs(messages: List<UIMessage>): List<ChatFileOutput> {
    data class Acc(
        var added: Int = 0,
        var removed: Int = 0,
        var wordCount: Int? = null,
        var isNew: Boolean = false,
        var lastOrder: Int = 0,
    )

    val byPath = linkedMapOf<String, Acc>()
    var order = 0

    messages.forEach { msg ->
        msg.parts.filterIsInstance<UIMessagePart.Tool>().forEach { tool ->
            val name = tool.toolName
            if (name != "workspace_write_file" && name != "workspace_edit_file") return@forEach
            val obj = runCatching { Json.parseToJsonElement(tool.input).jsonObject }.getOrNull()
                ?: return@forEach
            val rawPath = obj["path"]?.jsonPrimitive?.contentOrNull?.trim()
                ?.removePrefix("/workspace/")?.trimStart('/')
                ?.takeIf { it.isNotEmpty() } ?: return@forEach

            val acc = byPath.getOrPut(rawPath) { Acc() }
            acc.lastOrder = ++order

            if (name == "workspace_write_file") {
                val content = obj["content"]?.jsonPrimitive?.contentOrNull
                    ?: obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val lines = if (content.isEmpty()) 0 else content.lines().size
                acc.added += lines
                acc.isNew = true
                if (classifyFileCategory(rawPath.substringAfterLast('/')) == OutputFilter.DOCS) {
                    acc.wordCount = content.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
                }
            } else {
                val oldStr = obj["old_string"]?.jsonPrimitive?.contentOrNull
                    ?: obj["oldText"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val newStr = obj["new_string"]?.jsonPrimitive?.contentOrNull
                    ?: obj["newText"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val oldLines = if (oldStr.isEmpty()) 0 else oldStr.lines().size
                val newLines = if (newStr.isEmpty()) 0 else newStr.lines().size
                acc.removed += oldLines
                acc.added += newLines
            }
        }
    }

    return byPath.entries
        .sortedByDescending { it.value.lastOrder }
        .map { (path, acc) ->
            val fileName = path.substringAfterLast('/')
            val folder = path.substringBeforeLast('/', "")
            ChatFileOutput(
                path = path,
                fileName = fileName,
                folder = folder,
                addedLines = acc.added,
                removedLines = acc.removed,
                wordCount = acc.wordCount,
                isNew = acc.isNew,
                category = classifyFileCategory(fileName),
            )
        }
}

/**
 * Right-side Chat Inspector Drawer (opposite the left Chat History drawer).
 *
 * Houses everything scoped to the current conversation across 3 zero-overlap tabs:
 * - **Outputs**: Unified home for all Plans and created/edited workspace files (with
 *   `+lines / -lines` diff stats, folder grouping, search, and full-screen smart reader).
 * - **Swarm**: Live/archived Swarm summary, Members (1-tap to open full worker chat),
 *   and quick launch into the full Swarm Board & Graph.
 * - **Live**: Active `/goal` milestones, `/loop` runner, and real `/context` token meter.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatInspectorDrawerOverlay(
    visible: Boolean,
    currentConversationId: String,
    workspaceId: String?,
    messages: List<UIMessage>,
    artifacts: List<ConversationArtifact>,
    agentMode: AgentMode,
    goalState: ActiveGoalState?,
    loopState: ActiveLoopState?,
    swarmState: SwarmSessionState?,
    onClearGoal: () -> Unit,
    onClearLoop: () -> Unit,
    onOpenSwarmBoard: () -> Unit,
    onStopSwarm: () -> Unit,
    onClearSwarm: () -> Unit = {},
    onOpenWorkerChat: (String) -> Unit,
    onMentionPathInChat: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var readerItem by remember { mutableStateOf<InspectorReaderItem?>(null) }

    // Intercept system back / edge swipe: reader -> list -> close panel (never exit app)
    BackHandler(enabled = visible) {
        if (readerItem != null) {
            readerItem = null
        } else {
            onDismiss()
        }
    }

    // Key file extraction on tool-call count so streaming thinking tokens don't re-scan messages
    val toolPartCount = messages.sumOf { msg -> msg.parts.count { it is UIMessagePart.Tool } }
    val fileOutputs = remember(visible, toolPartCount) {
        if (!visible) emptyList() else extractChatFileOutputs(messages)
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
            )
        ) { it } + fadeIn(),
        exit = slideOutHorizontally(
            animationSpec = spring(stiffness = Spring.StiffnessMedium)
        ) { it } + fadeOut(),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.CenterEnd,
        ) {
            val isReaderFullScreen = readerItem != null
            Surface(
                modifier = Modifier
                    .then(
                        if (isReaderFullScreen) Modifier.fillMaxSize()
                        else Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(0.88f)
                            .widthIn(max = 460.dp)
                    ),
                shape = if (isReaderFullScreen) RoundedCornerShape(0.dp)
                else RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp,
                shadowElevation = 8.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                ) {
                    AnimatedContent(
                        targetState = readerItem,
                        transitionSpec = {
                            val dir = if (targetState != null) 1 else -1
                            (slideInHorizontally(
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessMediumLow,
                                )
                            ) { it / 4 * dir } + fadeIn()) togetherWith
                                (slideOutHorizontally { -it / 4 * dir } + fadeOut())
                        },
                        label = "inspector_reader_nav",
                    ) { activeReader ->
                        if (activeReader != null) {
                            InspectorFullScreenReader(
                                item = activeReader,
                                workspaceId = workspaceId,
                                onMentionPath = { path ->
                                    onMentionPathInChat("@/workspace/$path ")
                                    readerItem = null
                                    onDismiss()
                                },
                                onBack = { readerItem = null },
                            )
                        } else {
                            Column(modifier = Modifier.fillMaxSize()) {
                                // Panel Header
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = stringResource(R.string.chat_inspector_title),
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    )
                                    IconButton(onClick = onDismiss) {
                                        Icon(
                                            imageVector = HugeIcons.Cancel01,
                                            contentDescription = stringResource(R.string.actions_close),
                                        )
                                    }
                                }

                                // 3 Zero-Overlap Tabs: Outputs · Swarm · Live
                                SecondaryTabRow(
                                    selectedTabIndex = selectedTab,
                                    containerColor = Color.Transparent,
                                ) {
                                    val totalOutputs = fileOutputs.size + artifacts.size
                                    Tab(
                                        selected = selectedTab == 0,
                                        onClick = { selectedTab = 0 },
                                        text = {
                                            Text(
                                                if (totalOutputs > 0) "${stringResource(R.string.chat_inspector_tab_outputs)} ($totalOutputs)"
                                                else stringResource(R.string.chat_inspector_tab_outputs)
                                            )
                                        },
                                    )
                                    Tab(
                                        selected = selectedTab == 1,
                                        onClick = { selectedTab = 1 },
                                        text = { Text(stringResource(R.string.chat_inspector_tab_swarm)) },
                                    )
                                    Tab(
                                        selected = selectedTab == 2,
                                        onClick = { selectedTab = 2 },
                                        text = { Text(stringResource(R.string.chat_inspector_tab_live)) },
                                    )
                                }

                                when (selectedTab) {
                                    0 -> InspectorOutputsTab(
                                        fileOutputs = fileOutputs,
                                        artifacts = artifacts,
                                        onOpenArtifact = { readerItem = InspectorReaderItem.ArtifactItem(it) },
                                        onOpenFile = { readerItem = InspectorReaderItem.WorkspaceFileItem(it) },
                                    )
                                    1 -> InspectorSwarmTab(
                                        currentConversationId = currentConversationId,
                                        swarmState = swarmState,
                                        onOpenSwarmBoard = {
                                            onDismiss()
                                            onOpenSwarmBoard()
                                        },
                                        onStopSwarm = onStopSwarm,
                                        onClearSwarm = onClearSwarm,
                                        onOpenWorkerChat = { convId ->
                                            onDismiss()
                                            onOpenWorkerChat(convId)
                                        },
                                    )
                                    else -> InspectorLiveTab(
                                        messages = messages,
                                        agentMode = agentMode,
                                        goalState = goalState,
                                        loopState = loopState,
                                        onClearGoal = onClearGoal,
                                        onClearLoop = onClearLoop,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InspectorOutputsTab(
    fileOutputs: List<ChatFileOutput>,
    artifacts: List<ConversationArtifact>,
    onOpenArtifact: (ConversationArtifact) -> Unit,
    onOpenFile: (ChatFileOutput) -> Unit,
) {
    var filter by remember { mutableStateOf(OutputFilter.ALL) }
    var search by remember { mutableStateOf("") }
    val collapsedFolders = remember { mutableStateMapOf<String, Boolean>() }

    val q = search.trim().lowercase()
    val filteredArtifacts = remember(artifacts, filter, q) {
        if (filter != OutputFilter.ALL && filter != OutputFilter.PLANS) emptyList()
        else artifacts.filter {
            q.isEmpty() || it.title.lowercase().contains(q) || it.summary.lowercase().contains(q)
        }
    }
    val filteredFiles = remember(fileOutputs, filter, q) {
        if (filter == OutputFilter.PLANS) emptyList()
        else fileOutputs.filter { file ->
            (filter == OutputFilter.ALL || file.category == filter) &&
                (q.isEmpty() || file.path.lowercase().contains(q) || file.fileName.lowercase().contains(q))
        }
    }
    val shouldGroupByFolder = filteredFiles.size > 8 || filteredFiles.map { it.folder }.distinct().size > 2

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text(stringResource(R.string.chat_inspector_search_outputs)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutputFilter.entries.forEach { option ->
                FilterChip(
                    selected = filter == option,
                    onClick = { filter = option },
                    label = { Text(option.label, style = MaterialTheme.typography.labelSmall) },
                )
            }
        }

        if (filteredArtifacts.isEmpty() && filteredFiles.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.chat_inspector_outputs_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (filteredArtifacts.isNotEmpty()) {
                    items(filteredArtifacts, key = { "art_${it.id}" }) { art ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onOpenArtifact(art) },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = HugeIcons.FileEdit,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = art.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = art.kind.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Icon(
                                    imageVector = HugeIcons.ArrowRight01,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (shouldGroupByFolder) {
                    val grouped = filteredFiles.groupBy { it.folder.ifBlank { "/" } }
                    grouped.forEach { (folder, files) ->
                        val isCollapsed = collapsedFolders[folder] == true
                        item(key = "folder_$folder") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { collapsedFolders[folder] = !isCollapsed }
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = HugeIcons.Folder01,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "$folder (${files.size})",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Icon(
                                    imageVector = if (isCollapsed) HugeIcons.ArrowDown01 else HugeIcons.ArrowUp01,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (!isCollapsed) {
                            items(files, key = { "file_${it.path}" }) { file ->
                                OutputFileRow(file = file, onClick = { onOpenFile(file) })
                            }
                        }
                    }
                } else {
                    items(filteredFiles, key = { "file_${it.path}" }) { file ->
                        OutputFileRow(file = file, onClick = { onOpenFile(file) })
                    }
                }
            }
        }
    }
}

@Composable
private fun OutputFileRow(
    file: ChatFileOutput,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() },
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = when (file.category) {
                    OutputFilter.DOCS -> HugeIcons.FileScript
                    OutputFilter.CODE -> HugeIcons.Code
                    else -> HugeIcons.File02
                },
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.fileName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (file.folder.isNotBlank()) {
                    Text(
                        text = file.folder,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (file.addedLines > 0) {
                    Text(
                        text = "+${file.addedLines}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color(0xFF34C759),
                    )
                }
                if (file.removedLines > 0) {
                    Text(
                        text = "-${file.removedLines}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                file.wordCount?.takeIf { it > 0 }?.let { words ->
                    Text(
                        text = "${words}w",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun InspectorFullScreenReader(
    item: InspectorReaderItem,
    workspaceId: String?,
    onMentionPath: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val workspaceRepo: WorkspaceRepository = koinInject()

    when (item) {
        is InspectorReaderItem.ArtifactItem -> {
            var showRaw by remember(item.artifact.id) { mutableStateOf(false) }
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(HugeIcons.ArrowLeft01, contentDescription = null)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.artifact.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = item.artifact.kind.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    TextButton(onClick = { showRaw = !showRaw }) {
                        Text(
                            if (showRaw) stringResource(R.string.workspace_editor_preview)
                            else stringResource(R.string.workspace_editor_source)
                        )
                    }
                    IconButton(onClick = { context.writeClipboardText(item.artifact.contentMarkdown) }) {
                        Icon(HugeIcons.Copy01, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
                HorizontalDivider()
                if (showRaw) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                    ) {
                        Text(
                            text = item.artifact.contentMarkdown,
                            fontFamily = JetbrainsMono,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        )
                    }
                } else {
                    val chunks = remember(item.artifact.contentMarkdown) {
                        splitMarkdownIntoLazyChunks(item.artifact.contentMarkdown)
                    }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        itemsIndexed(chunks, key = { idx, _ -> idx }) { _, chunk ->
                            MarkdownBlock(
                                content = chunk,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                            )
                        }
                    }
                }
            }
        }

        is InspectorReaderItem.WorkspaceFileItem -> {
            val file = item.file
            val ext = file.fileName.substringAfterLast('.', "").lowercase()
            val isWeb = ext in setOf("html", "htm", "svg")
            val isMd = ext in setOf("md", "markdown")
            var showPreview by remember(file.path) { mutableStateOf(isWeb || isMd) }
            var loading by remember(file.path) { mutableStateOf(true) }
            var content by remember(file.path) { mutableStateOf("") }
            var error by remember(file.path) { mutableStateOf<String?>(null) }
            var rootDir by remember(workspaceId) { mutableStateOf<File?>(null) }
            val exportLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("*/*"),
            ) { uri ->
                val wsId = workspaceId ?: return@rememberLauncherForActivityResult
                if (uri == null) return@rememberLauncherForActivityResult
                val out = context.contentResolver.openOutputStream(uri) ?: return@rememberLauncherForActivityResult
                scope.launch {
                    runCatching {
                        out.use { stream ->
                            workspaceRepo.exportFile(wsId, WorkspaceStorageArea.FILES, file.path, stream)
                        }
                    }
                }
            }

            LaunchedEffect(workspaceId, file.path) {
                loading = true
                error = null
                val wsId = workspaceId
                if (wsId.isNullOrBlank()) {
                    error = "No active workspace"
                    loading = false
                    return@LaunchedEffect
                }
                rootDir = runCatching { workspaceRepo.resolveFile(wsId, WorkspaceStorageArea.FILES, "") }.getOrNull()
                runCatching {
                    workspaceRepo.readTextForPreview(wsId, WorkspaceStorageArea.FILES, file.path)
                }.onSuccess {
                    content = it
                    loading = false
                }.onFailure {
                    error = it.message ?: "Failed to read file"
                    loading = false
                }
            }

            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(HugeIcons.ArrowLeft01, contentDescription = null)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = file.fileName,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "/workspace/${file.path}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if ((isWeb || isMd) && !loading && error == null) {
                        TextButton(onClick = { showPreview = !showPreview }) {
                            Text(
                                if (showPreview) stringResource(R.string.workspace_editor_source)
                                else stringResource(R.string.workspace_editor_preview)
                            )
                        }
                    }
                    IconButton(onClick = { onMentionPath(file.path) }) {
                        Icon(
                            HugeIcons.MessageAdd01,
                            contentDescription = stringResource(R.string.workspace_mention_in_chat),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = { exportLauncher.launch(file.fileName) }) {
                        Icon(
                            HugeIcons.FileImport,
                            contentDescription = stringResource(R.string.common_export),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = {
                        val wsId = workspaceId ?: return@IconButton
                        scope.launch {
                            runCatching {
                                val dir = File(context.cacheDir, "workspace_share").apply { mkdirs() }
                                val shared = File(dir, file.fileName)
                                shared.outputStream().use { out ->
                                    workspaceRepo.exportFile(wsId, WorkspaceStorageArea.FILES, file.path, out)
                                }
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    shared,
                                )
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/octet-stream"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(intent, null))
                            }
                        }
                    }) {
                        Icon(
                            HugeIcons.Share08,
                            contentDescription = stringResource(R.string.common_share),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = { context.writeClipboardText(content) }) {
                        Icon(HugeIcons.Copy01, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
                HorizontalDivider()
                when {
                    loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    error != null -> Box(Modifier.fillMaxSize().padding(16.dp)) {
                        Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
                    }
                    showPreview && isWeb -> WorkspaceWebPreview(
                        content = content,
                        relativePath = file.path,
                        workspaceRootDir = rootDir,
                        isSvg = ext == "svg",
                        modifier = Modifier.fillMaxSize(),
                    )
                    showPreview && isMd -> {
                        val mdChunks = remember(content) { splitMarkdownIntoLazyChunks(content) }
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            itemsIndexed(mdChunks, key = { idx, _ -> idx }) { _, chunk ->
                                MarkdownBlock(
                                    content = chunk,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp),
                                )
                            }
                        }
                    }
                    else -> Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                    ) {
                        Text(
                            text = content,
                            fontFamily = JetbrainsMono,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InspectorSwarmTab(
    currentConversationId: String,
    swarmState: SwarmSessionState?,
    onOpenSwarmBoard: () -> Unit,
    onStopSwarm: () -> Unit,
    onClearSwarm: () -> Unit,
    onOpenWorkerChat: (String) -> Unit,
) {
    if (swarmState == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.chat_inspector_swarm_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item("swarm_header_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PixelBeeAvatar(role = SwarmRole.COORDINATOR, size = 26.dp)
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = swarmState.title,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (swarmState.isLive) stringResource(R.string.swarm_live_badge)
                                else stringResource(R.string.swarm_done_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (swarmState.isLive) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onOpenSwarmBoard) {
                            Text(stringResource(R.string.swarm_open_ui))
                        }
                        if (swarmState.isLive) {
                            TextButton(onClick = onStopSwarm) {
                                Text(
                                    text = stringResource(R.string.goal_banner_stop),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        } else {
                            TextButton(onClick = onClearSwarm) {
                                Text(
                                    text = stringResource(R.string.swarm_clear_from_panel),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        val coordinatorId = swarmState.conversationId.toString()
        val isViewingWorker = currentConversationId != coordinatorId
        if (isViewingWorker) {
            item("back_to_coordinator") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenWorkerChat(coordinatorId) },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PixelBeeAvatar(role = SwarmRole.COORDINATOR, size = 28.dp, isActive = swarmState.isLive)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.swarm_return_to_main_agent),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                text = "@coordinator",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            )
                        }
                        Icon(
                            imageVector = HugeIcons.ArrowRight01,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
        }

        val workers = swarmState.members.filter { it.name != "coordinator" }
        items(workers, key = { it.name }) { member ->
            val convId = member.conversationId
            val isCurrentHere = !convId.isNullOrBlank() && convId == currentConversationId
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = !convId.isNullOrBlank() && !isCurrentHere) {
                        if (!convId.isNullOrBlank()) onOpenWorkerChat(convId)
                    },
                shape = RoundedCornerShape(12.dp),
                color = if (isCurrentHere) {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                border = BorderStroke(
                    1.dp,
                    if (isCurrentHere) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PixelBeeAvatar(role = member.role, size = 28.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "@${member.name} · ${member.role.label}",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = member.lastPostPreview.ifBlank { member.brief },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!convId.isNullOrBlank()) {
                        Icon(
                            imageVector = HugeIcons.ArrowRight01,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InspectorLiveTab(
    messages: List<UIMessage>,
    agentMode: AgentMode,
    goalState: ActiveGoalState?,
    loopState: ActiveLoopState?,
    onClearGoal: () -> Unit,
    onClearLoop: () -> Unit,
) {
    val latestUsage = remember(messages) {
        messages.asReversed().firstOrNull { it.usage != null }?.usage
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (goalState != null) {
            item("live_goal") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = goalState.planTitle ?: goalState.goal,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            TextButton(onClick = onClearGoal) {
                                Text(stringResource(R.string.goal_banner_stop))
                            }
                        }
                        if (goalState.milestones.isNotEmpty()) {
                            val progress = goalState.completedMilestoneCount.toFloat() /
                                goalState.totalMilestoneCount.coerceAtLeast(1)
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                            )
                            goalState.milestones.forEach { m ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (m.done) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                    )
                                    Text(
                                        text = m.title,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            textDecoration = if (m.done) TextDecoration.LineThrough else TextDecoration.None,
                                        ),
                                        color = if (m.done) MaterialTheme.colorScheme.onSurfaceVariant
                                        else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (loopState != null) {
            item("live_loop") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.loop_banner_title, loopState.intervalLabel, loopState.runCount),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = loopState.prompt,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        TextButton(onClick = onClearLoop) {
                            Text(stringResource(R.string.goal_banner_stop))
                        }
                    }
                }
            }
        }

        item("live_context") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.actions_context_dialog_title),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                    Text(
                        text = stringResource(R.string.actions_context_mode_row, agentMode.label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    latestUsage?.let { usage ->
                        if (usage.promptTokens > 0) {
                            Text(
                                text = stringResource(
                                    R.string.actions_context_provider_prompt,
                                    usage.promptTokens.formatNumber(),
                                ),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (usage.cachedTokens > 0 && usage.promptTokens > 0) {
                            val hit = usage.cachedTokens.coerceAtMost(usage.promptTokens)
                            val miss = usage.promptTokens - hit
                            val rate = hit * 100 / usage.promptTokens
                            Text(
                                text = stringResource(
                                    R.string.actions_context_provider_cache,
                                    hit.formatNumber(),
                                    miss.formatNumber(),
                                    rate,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
