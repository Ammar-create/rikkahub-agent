package me.rerere.rikkahub.ui.pages.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dokar.sonner.ToastType
import kotlinx.coroutines.launch
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.providers.ninerouter.NINEROUTER_BASE_URL
import me.rerere.ai.provider.providers.ninerouter.NINEROUTER_PORT
import me.rerere.ai.provider.providers.ninerouter.NineRouterRequestLog
import me.rerere.ai.provider.providers.ninerouter.NineRouterService
import me.rerere.ai.provider.providers.ninerouter.NineRouterState
import me.rerere.ai.provider.providers.ninerouter.NineRouterStatus
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.AlertCircle
import me.rerere.hugeicons.stroke.Camera01
import me.rerere.hugeicons.stroke.ChartColumn
import me.rerere.hugeicons.stroke.CheckmarkCircle01
import me.rerere.hugeicons.stroke.Copy01
import me.rerere.hugeicons.stroke.Download01
import me.rerere.hugeicons.stroke.Internet
import me.rerere.hugeicons.stroke.Play
import me.rerere.hugeicons.stroke.Refresh01
import me.rerere.hugeicons.stroke.Refresh03
import me.rerere.hugeicons.stroke.Settings03
import me.rerere.hugeicons.stroke.Stop
import me.rerere.hugeicons.stroke.View
import me.rerere.hugeicons.stroke.ViewOff
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.ui.components.ai.NineRouterQuotaSheet
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.QRCode
import me.rerere.rikkahub.ui.components.ui.Tag
import me.rerere.rikkahub.ui.components.ui.TagType
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.theme.CustomColors
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.koin.compose.koinInject
import java.net.NetworkInterface

@Composable
fun SettingNineRouterPage(
    service: NineRouterService = koinInject(),
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var refreshSignal by remember { mutableIntStateOf(0) }

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("9Router Command Station") },
                navigationIcon = { BackButton() },
                actions = {
                    IconButton(
                        onClick = { refreshSignal++ },
                    ) {
                        Icon(HugeIcons.Refresh01, contentDescription = "Refresh status")
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = CustomColors.topBarColors,
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = CustomColors.topBarColors.containerColor,
    ) { innerPadding ->
        NineRouterStationContent(
            modifier = Modifier.padding(top = innerPadding.calculateTopPadding()),
            service = service,
            refreshSignal = refreshSignal,
        )
    }
}

@Composable
fun NineRouterStationContent(
    modifier: Modifier = Modifier,
    provider: ProviderSetting.NineRouter? = null,
    onEditProvider: ((ProviderSetting.NineRouter) -> Unit)? = null,
    service: NineRouterService = koinInject(),
    refreshSignal: Int = 0,
) {
    val navController = LocalNavController.current
    val toaster = LocalToaster.current
    val clipboardManager = LocalClipboardManager.current
    val settingsStore = koinInject<SettingsStore>()
    val settings by settingsStore.settingsFlow.collectAsStateWithLifecycle()
    val coroutineScope = rememberCoroutineScope()

    val activeProvider = provider
        ?: settings.providers.filterIsInstance<ProviderSetting.NineRouter>().firstOrNull()
    val activeBaseUrl = activeProvider?.baseUrl?.trim()?.takeIf { it.isNotBlank() }
        ?: NINEROUTER_BASE_URL
    val activeApiKey = activeProvider?.apiKey.orEmpty()

    var state by remember { mutableStateOf(NineRouterState()) }
    var requests by remember { mutableStateOf<List<NineRouterRequestLog>>(emptyList()) }
    var requestsError by remember { mutableStateOf<String?>(null) }
    var isOperating by remember { mutableStateOf(false) }
    var operationStatusText by remember { mutableStateOf<String?>(null) }
    var showQuotaSheet by remember { mutableStateOf(false) }
    var qrDialogUrl by remember { mutableStateOf<String?>(null) }

    var baseUrlInput by remember(activeProvider?.id, activeProvider?.baseUrl) {
        mutableStateOf(activeBaseUrl)
    }
    var apiKeyInput by remember(activeProvider?.id, activeProvider?.apiKey) {
        mutableStateOf(activeApiKey)
    }
    var apiKeyVisible by remember { mutableStateOf(false) }

    val lanIp = remember { getLanIpAddress() }
    val parsedBaseUrl = remember(activeBaseUrl) { activeBaseUrl.toHttpUrlOrNull() }
    val gatewayPort = parsedBaseUrl?.port ?: NINEROUTER_PORT
    val dashboardUrl = remember(activeBaseUrl) {
        parsedBaseUrl?.newBuilder()
            ?.encodedPath("/dashboard")
            ?.query(null)
            ?.fragment(null)
            ?.build()
            ?.toString()
            ?: "http://127.0.0.1:$NINEROUTER_PORT/dashboard"
    }
    val lanUrl = remember(lanIp, activeBaseUrl) {
        if (lanIp != null) {
            parsedBaseUrl?.newBuilder()
                ?.host(lanIp)
                ?.build()
                ?.toString()
                ?: "http://$lanIp:$gatewayPort/v1"
        } else {
            activeBaseUrl
        }
    }

    fun refresh() {
        coroutineScope.launch {
            state = service.checkStatus(activeBaseUrl, activeApiKey)
            service.fetchRecentRequests(limit = 15)
                .onSuccess { list ->
                    requests = list
                    requestsError = null
                }
                .onFailure { err ->
                    requests = emptyList()
                    requestsError = err.message ?: "Failed to read request logs from SQLite."
                }
        }
    }

    LaunchedEffect(activeBaseUrl, activeApiKey, refreshSignal) {
        refresh()
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Section 1: Engine Status & Smart Primary Action Button
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = CustomColors.listItemColors.containerColor,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val isOnline = state.status == NineRouterStatus.ONLINE
                        val isStopped = state.status == NineRouterStatus.STOPPED
                        Surface(
                            shape = CircleShape,
                            color = when {
                                isOnline -> MaterialTheme.colorScheme.primaryContainer
                                isStopped -> MaterialTheme.colorScheme.secondaryContainer
                                else -> MaterialTheme.colorScheme.errorContainer
                            },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isOnline) {
                                        HugeIcons.CheckmarkCircle01
                                    } else {
                                        HugeIcons.AlertCircle
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(28.dp),
                                    tint = when {
                                        isOnline -> MaterialTheme.colorScheme.onPrimaryContainer
                                        isStopped -> MaterialTheme.colorScheme.onSecondaryContainer
                                        else -> MaterialTheme.colorScheme.onErrorContainer
                                    },
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when (state.status) {
                                    NineRouterStatus.ONLINE -> "Gateway is Online (:$gatewayPort)"
                                    NineRouterStatus.STOPPED -> "Gateway is Stopped"
                                    NineRouterStatus.NOT_INSTALLED -> "Gateway Not Installed"
                                    NineRouterStatus.NO_WORKSPACE -> "Workspace Required"
                                },
                                style = MaterialTheme.typography.titleMedium,
                            )
                            val subtext = operationStatusText ?: when (state.status) {
                                NineRouterStatus.ONLINE -> buildString {
                                    if (state.pids.isNotEmpty()) {
                                        append("PID: ${state.pids.joinToString()}")
                                    }
                                    if (state.ramMb != null) {
                                        if (isNotEmpty()) append(" | ")
                                        append("RAM: ${state.ramMb} MB")
                                    }
                                    if (state.requiresApiKey) {
                                        if (isNotEmpty()) append(" · ")
                                        append("API key required")
                                    }
                                    if (isEmpty()) {
                                        append("Listening on $activeBaseUrl")
                                    }
                                }
                                NineRouterStatus.STOPPED -> "Ready to auto-wake or manually start"
                                NineRouterStatus.NOT_INSTALLED -> "Tap Install 9Router to install Node.js & gateway"
                                NineRouterStatus.NO_WORKSPACE -> "Set up a Linux Workspace first in Extensions → Workspace"
                            }
                            Text(
                                text = subtext,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    // Primary Adaptive Action Button
                    when (state.status) {
                        NineRouterStatus.NO_WORKSPACE -> {
                            Button(
                                onClick = { navController.navigate(Screen.Workspaces) },
                                enabled = !isOperating,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(
                                    HugeIcons.Settings03,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Open Workspace Setup")
                            }
                        }

                        NineRouterStatus.NOT_INSTALLED -> {
                            Button(
                                onClick = {
                                    isOperating = true
                                    operationStatusText = "Installing Node.js & 9Router..."
                                    coroutineScope.launch {
                                        service.install { msg -> operationStatusText = msg }
                                            .onSuccess {
                                                toaster.show("9Router installed", type = ToastType.Success)
                                            }
                                            .onFailure { err ->
                                                toaster.show(
                                                    "Install failed: ${err.message}",
                                                    type = ToastType.Error,
                                                )
                                            }
                                        operationStatusText = null
                                        refresh()
                                        isOperating = false
                                    }
                                },
                                enabled = !isOperating,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (isOperating) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(operationStatusText ?: "Installing Node.js & 9Router...")
                                } else {
                                    Icon(
                                        HugeIcons.Download01,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Install 9Router")
                                }
                            }
                        }

                        NineRouterStatus.STOPPED -> {
                            Button(
                                onClick = {
                                    isOperating = true
                                    operationStatusText = "Starting 9Router gateway..."
                                    coroutineScope.launch {
                                        service.start(activeBaseUrl, activeApiKey)
                                            .onSuccess {
                                                if (activeProvider != null && !activeProvider.enabled) {
                                                    settingsStore.update { current ->
                                                        current.copy(
                                                            providers = current.providers.map { p ->
                                                                if (p.id == activeProvider.id && p is ProviderSetting.NineRouter) {
                                                                    p.copy(enabled = true)
                                                                } else {
                                                                    p
                                                                }
                                                            }
                                                        )
                                                    }
                                                }
                                                toaster.show("9Router online", type = ToastType.Success)
                                            }
                                            .onFailure { err ->
                                                toaster.show(
                                                    "Failed to start: ${err.message}",
                                                    type = ToastType.Error,
                                                )
                                            }
                                        operationStatusText = null
                                        refresh()
                                        isOperating = false
                                    }
                                },
                                enabled = !isOperating,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (isOperating) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Starting...")
                                } else {
                                    Icon(
                                        HugeIcons.Play,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Start Gateway")
                                }
                            }
                        }

                        NineRouterStatus.ONLINE -> {
                            Button(
                                onClick = {
                                    isOperating = true
                                    operationStatusText = "Stopping 9Router..."
                                    coroutineScope.launch {
                                        service.stop(activeBaseUrl)
                                            .onSuccess {
                                                toaster.show("9Router stopped", type = ToastType.Success)
                                            }
                                            .onFailure { err ->
                                                toaster.show(
                                                    "Failed to stop: ${err.message}",
                                                    type = ToastType.Error,
                                                )
                                            }
                                        operationStatusText = null
                                        refresh()
                                        isOperating = false
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                                enabled = !isOperating,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (isOperating) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = MaterialTheme.colorScheme.onError,
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Stopping...")
                                } else {
                                    Icon(
                                        HugeIcons.Stop,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Stop Gateway")
                                }
                            }
                        }
                    }

                    // Secondary Buttons Row
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                navController.navigate(
                                    Screen.WebView(
                                        url = dashboardUrl,
                                        title = "9Router Dashboard",
                                    )
                                )
                            },
                            enabled = state.status == NineRouterStatus.ONLINE && !isOperating,
                        ) {
                            Icon(
                                HugeIcons.Internet,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Web Dashboard")
                        }

                        OutlinedButton(
                            onClick = { showQuotaSheet = true },
                        ) {
                            Icon(
                                HugeIcons.ChartColumn,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Quota HUD")
                        }

                        OutlinedButton(
                            onClick = {
                                isOperating = true
                                operationStatusText = "Syncing models..."
                                coroutineScope.launch {
                                    runCatching {
                                        service.fetchModels(activeBaseUrl, activeApiKey)
                                    }.onSuccess { remoteModels ->
                                        if (activeProvider != null) {
                                            settingsStore.update { current ->
                                                current.copy(
                                                    providers = current.providers.map { p ->
                                                        if (p.id == activeProvider.id && p is ProviderSetting.NineRouter) {
                                                            val existingMap = p.models.associateBy { it.modelId }
                                                            val mergedModels = remoteModels.map { rm ->
                                                                val existing = existingMap[rm.modelId]
                                                                if (existing != null) rm.copy(id = existing.id) else rm
                                                            }
                                                            p.copy(
                                                                enabled = true,
                                                                models = mergedModels,
                                                            )
                                                        } else {
                                                            p
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                        toaster.show(
                                            "Synced ${remoteModels.size} models",
                                            type = ToastType.Success,
                                        )
                                    }.onFailure { err ->
                                        toaster.show(
                                            "Sync failed: ${err.message}",
                                            type = ToastType.Error,
                                        )
                                    }
                                    operationStatusText = null
                                    isOperating = false
                                }
                            },
                            enabled = state.status == NineRouterStatus.ONLINE && !isOperating,
                        ) {
                            Icon(
                                HugeIcons.Refresh03,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sync Models")
                        }
                    }
                }
            }
        }

        // Section 2: Connection Settings
        if (activeProvider != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = CustomColors.listItemColors.containerColor,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "Connection Settings",
                            style = MaterialTheme.typography.titleMedium,
                        )

                        OutlinedTextField(
                            value = baseUrlInput,
                            onValueChange = { baseUrlInput = it.trim() },
                            label = { Text("Base URL") },
                            placeholder = { Text(NINEROUTER_BASE_URL) },
                            singleLine = true,
                            isError = baseUrlInput.isNotBlank() && baseUrlInput.toHttpUrlOrNull() == null,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        OutlinedTextField(
                            value = apiKeyInput,
                            onValueChange = { apiKeyInput = it.trim() },
                            label = { Text("API Key (optional)") },
                            placeholder = { Text("Required only if enabled in 9Router") },
                            singleLine = true,
                            visualTransformation = if (apiKeyVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(onClick = { apiKeyVisible = !apiKeyVisible }) {
                                    Icon(
                                        imageVector = if (apiKeyVisible) HugeIcons.ViewOff else HugeIcons.View,
                                        contentDescription = if (apiKeyVisible) "Hide API Key" else "Show API Key",
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        val dirty = baseUrlInput != activeBaseUrl || apiKeyInput != activeApiKey
                        val validUrl = baseUrlInput.isNotBlank() && baseUrlInput.toHttpUrlOrNull() != null
                        Button(
                            onClick = {
                                val updated = activeProvider.copy(
                                    baseUrl = baseUrlInput.trimEnd('/'),
                                    apiKey = apiKeyInput,
                                )
                                if (onEditProvider != null) {
                                    onEditProvider(updated)
                                } else {
                                    coroutineScope.launch {
                                        settingsStore.update { current ->
                                            current.copy(
                                                providers = current.providers.map { p ->
                                                    if (p.id == updated.id) updated else p
                                                }
                                            )
                                        }
                                        toaster.show("Connection settings saved", type = ToastType.Success)
                                    }
                                }
                            },
                            enabled = dirty && validUrl && !isOperating,
                            modifier = Modifier.align(Alignment.End),
                        ) {
                            Text("Save Connection")
                        }
                    }
                }
            }
        }

        // Section 3: Package Version
        item {
            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Package Version",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "Current: ${state.currentVersion ?: "unknown"} · Latest: ${state.latestVersion ?: "unknown"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    when {
                        state.hasUpdate -> {
                            Button(
                                onClick = {
                                    isOperating = true
                                    operationStatusText = "Updating 9Router..."
                                    coroutineScope.launch {
                                        toaster.show("Updating 9Router...", type = ToastType.Info)
                                        service.update(activeBaseUrl, activeApiKey)
                                            .onSuccess {
                                                toaster.show(
                                                    "9Router updated successfully",
                                                    type = ToastType.Success,
                                                )
                                            }
                                            .onFailure { err ->
                                                toaster.show(
                                                    "Update failed: ${err.message}",
                                                    type = ToastType.Error,
                                                )
                                            }
                                        operationStatusText = null
                                        refresh()
                                        isOperating = false
                                    }
                                },
                                enabled = !isOperating,
                            ) {
                                Icon(
                                    HugeIcons.Download01,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Update")
                            }
                        }

                        state.currentVersion != null && state.latestVersion != null -> {
                            Tag(type = TagType.SUCCESS) {
                                Text("Up to date")
                            }
                        }

                        state.status == NineRouterStatus.NOT_INSTALLED ||
                            state.status == NineRouterStatus.NO_WORKSPACE -> {
                            Tag(type = TagType.DEFAULT) {
                                Text("Not installed")
                            }
                        }

                        else -> {
                            Tag(type = TagType.DEFAULT) {
                                Text("Not checked")
                            }
                        }
                    }
                }
            }
        }

        // Section 4: LAN Exposure & Pairing
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = CustomColors.listItemColors.containerColor,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "LAN Exposure & Pairing",
                        style = MaterialTheme.typography.titleMedium,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Local Endpoint",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = activeBaseUrl,
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        IconButton(
                            onClick = {
                                clipboardManager.setText(AnnotatedString(activeBaseUrl))
                                toaster.show("Copied local URL", type = ToastType.Success)
                            },
                        ) {
                            Icon(HugeIcons.Copy01, contentDescription = "Copy Local URL")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "LAN Endpoint",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = lanUrl,
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        IconButton(
                            onClick = {
                                clipboardManager.setText(AnnotatedString(lanUrl))
                                toaster.show("Copied LAN URL", type = ToastType.Success)
                            },
                        ) {
                            Icon(HugeIcons.Copy01, contentDescription = "Copy LAN URL")
                        }
                        IconButton(
                            onClick = { qrDialogUrl = lanUrl },
                        ) {
                            Icon(HugeIcons.Camera01, contentDescription = "Show Pairing QR Code")
                        }
                    }
                }
            }
        }

        // Section 5: Mini Request Inspector
        item {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Mini Request Inspector",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = "Last 15 requests from /root/.9router/db/data.sqlite",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (requestsError != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = CustomColors.listItemColors.containerColor,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            HugeIcons.AlertCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = requestsError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else if (requests.isEmpty()) {
            item {
                Text(
                    text = "No recent requests recorded in SQLite.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        } else {
            items(requests, key = { it.id }) { req ->
                RequestLogItem(req = req)
            }
        }
    }

    if (showQuotaSheet) {
        NineRouterQuotaSheet(
            onDismiss = { showQuotaSheet = false },
            service = service,
        )
    }

    qrDialogUrl?.let { url ->
        AlertDialog(
            onDismissRequest = { qrDialogUrl = null },
            title = { Text("Pairing QR Code") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        text = "Scan from external devices on the same Wi-Fi to connect to 9Router:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    QRCode(
                        value = url,
                        modifier = Modifier.size(220.dp),
                    )
                    Text(
                        text = url,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { qrDialogUrl = null }) {
                    Text("Close")
                }
            },
        )
    }
}

@Composable
private fun RequestLogItem(req: NineRouterRequestLog) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = CustomColors.listItemColors.containerColor,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = req.model,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Tag(
                    type = if (req.status.lowercase() in listOf("ok", "success", "200")) {
                        TagType.SUCCESS
                    } else {
                        TagType.ERROR
                    },
                ) {
                    Text(req.status.ifBlank { "unknown" })
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Tag(type = TagType.INFO) {
                    Text(req.provider.ifBlank { "gateway" })
                }
                Text(
                    text = "In: ${req.promptTokens} · Out: ${req.completionTokens}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (req.latencyMs != null) {
                    Text(
                        text = "${req.latencyMs} ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                val timeStr = req.timestamp.substringAfter("T").substringBefore(".")
                Text(
                    text = timeStr.ifBlank { req.timestamp },
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun getLanIpAddress(): String? {
    return runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is java.net.Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
    }.getOrNull()
}
