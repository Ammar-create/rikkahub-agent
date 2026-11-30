package me.rerere.rikkahub.ui.pages.extensions.workspace

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dokar.sonner.ToastType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.richtext.MarkdownBlock
import me.rerere.rikkahub.ui.components.webview.WebView
import me.rerere.rikkahub.ui.components.webview.rememberWebViewState
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.ui.theme.JetbrainsMono
import me.rerere.workspace.WorkspaceStorageArea
import org.koin.compose.koinInject
import java.io.File

/**
 * Workspace file editor & live preview page.
 *
 * - FILES area supports editing and saving; LINUX (rootfs) area is read-only.
 * - HTML/SVG previews resolve relative CSS, JS, images, and fonts directly from the
 *   sandboxed workspace directory via [WorkspacePreviewInterceptor].
 * - Markdown files (.md / .markdown) render in a full Markdown reader with a Source toggle.
 */
@Composable
fun WorkspaceFileEditorPage(
    id: String,
    area: WorkspaceStorageArea,
    path: String,
) {
    val repository = koinInject<WorkspaceRepository>()
    val toaster = LocalToaster.current
    val scope = rememberCoroutineScope()
    val editable = area == WorkspaceStorageArea.FILES
    val fileName = path.substringAfterLast('/').ifBlank { path }
    val extension = fileName.substringAfterLast('.', "").lowercase()
    val isWebPreview = extension in setOf("html", "htm", "svg")
    val isMarkdownPreview = extension in setOf("md", "markdown")
    val supportsPreview = isWebPreview || isMarkdownPreview
    var showPreview by rememberSaveable(id, area, path) { mutableStateOf(supportsPreview) }

    val textState = rememberTextFieldState()
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var workspaceRootDir by remember(id, area) { mutableStateOf<File?>(null) }

    val readFailedLabel = stringResource(R.string.workspace_editor_read_failed)
    val savedLabel = stringResource(R.string.workspace_editor_saved)
    val saveFailedLabel = stringResource(R.string.workspace_editor_save_failed)

    LaunchedEffect(id, area, path) {
        loading = true
        loadError = null
        workspaceRootDir = runCatching { repository.resolveFile(id, area, "") }.getOrNull()
        runCatching {
            repository.readTextForPreview(id, area, path)
        }.onSuccess { content ->
            textState.setTextAndPlaceCursorAtEnd(content)
            loading = false
        }.onFailure {
            loadError = it.message ?: readFailedLabel
            loading = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = fileName,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = { BackButton() },
                actions = {
                    if (supportsPreview && !loading && loadError == null) {
                        TextButton(onClick = { showPreview = !showPreview }) {
                            Text(
                                if (showPreview) stringResource(R.string.workspace_editor_source)
                                else stringResource(R.string.workspace_editor_preview)
                            )
                        }
                    }
                    if (editable && !loading && loadError == null) {
                        TextButton(
                            onClick = {
                                if (saving) return@TextButton
                                saving = true
                                scope.launch {
                                    runCatching {
                                        repository.writeText(
                                            id = id,
                                            path = path,
                                            text = textState.text.toString(),
                                            overwrite = true,
                                        )
                                    }.onSuccess {
                                        toaster.show(savedLabel, type = ToastType.Success)
                                    }.onFailure {
                                        toaster.show(it.message ?: saveFailedLabel, type = ToastType.Error)
                                    }
                                    saving = false
                                }
                            },
                            enabled = !saving,
                        ) {
                            Text(stringResource(R.string.common_save))
                        }
                    }
                },
                colors = CustomColors.topBarColors,
            )
        },
        containerColor = CustomColors.topBarColors.containerColor,
    ) { innerPadding ->
        when {
            loading -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }

            loadError != null -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp),
            ) {
                Text(
                    text = loadError ?: "",
                    color = MaterialTheme.colorScheme.error,
                )
            }

            showPreview && isMarkdownPreview -> {
                val mdChunks = remember(textState.text.toString()) {
                    splitMarkdownIntoLazyChunks(textState.text.toString())
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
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

            showPreview && isWebPreview -> WorkspaceWebPreview(
                content = textState.text.toString(),
                relativePath = path,
                workspaceRootDir = workspaceRootDir,
                isSvg = extension == "svg",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            )

            else -> TextField(
                state = textState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding(),
                readOnly = !editable,
                lineLimits = TextFieldLineLimits.MultiLine(),
                textStyle = LocalTextStyle.current.copy(
                    fontFamily = JetbrainsMono,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                ),
            )
        }
    }
}

/**
 * Splits a Markdown document into fence-safe chunks so long docs render inside a LazyColumn
 * without measuring the entire document on a single UI frame.
 */
internal fun splitMarkdownIntoLazyChunks(markdown: String, maxChunkChars: Int = 1800): List<String> {
    if (markdown.length <= maxChunkChars) return listOf(markdown)
    val chunks = mutableListOf<String>()
    val current = StringBuilder()
    var inFence = false
    markdown.lineSequence().forEach { line ->
        val trimmed = line.trimStart()
        if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
            inFence = !inFence
        }
        current.appendLine(line)
        if (!inFence && current.length >= maxChunkChars && trimmed.isEmpty()) {
            chunks.add(current.toString().trimEnd())
            current.clear()
        }
    }
    if (current.isNotEmpty()) {
        chunks.add(current.toString().trimEnd())
    }
    return chunks.ifEmpty { listOf(markdown) }
}

@Composable
internal fun WorkspaceWebPreview(
    content: String,
    relativePath: String,
    workspaceRootDir: File?,
    isSvg: Boolean,
    modifier: Modifier = Modifier,
) {
    var readyToInflate by remember(relativePath) { mutableStateOf(false) }
    LaunchedEffect(relativePath) {
        delay(180)
        readyToInflate = true
    }
    if (!readyToInflate) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    val baseUrl = remember(relativePath) {
        WorkspacePreviewInterceptor.baseUrlForPath(relativePath)
    }
    val state = rememberWebViewState(
        data = content,
        baseUrl = baseUrl,
        mimeType = if (isSvg) "image/svg+xml" else "text/html",
        settings = {
            allowFileAccess = false
            allowContentAccess = false
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
        },
        onInterceptRequest = { request ->
            WorkspacePreviewInterceptor.intercept(workspaceRootDir, request)
        },
    )
    WebView(state = state, modifier = modifier)
}
