package me.rerere.rikkahub.ui.pages.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Alert01
import me.rerere.hugeicons.stroke.Clock02
import me.rerere.hugeicons.stroke.Connect
import me.rerere.hugeicons.stroke.Console
import me.rerere.hugeicons.stroke.Earth
import me.rerere.hugeicons.stroke.Robot01
import me.rerere.hugeicons.stroke.ServerStack01
import me.rerere.hugeicons.stroke.Shield01
import me.rerere.hugeicons.stroke.SmartPhone01
import me.rerere.hugeicons.stroke.Telegram
import me.rerere.hugeicons.stroke.Tick01
import me.rerere.hugeicons.stroke.Wrench01
import me.rerere.hugeicons.stroke.Zap
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.utils.plus

@Composable
fun SettingAgentHubPage() {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val navController = LocalNavController.current

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.setting_page_cat_agent)) },
                navigationIcon = { BackButton() },
                scrollBehavior = scrollBehavior,
                colors = CustomColors.topBarColors,
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = CustomColors.topBarColors.containerColor,
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding + PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    item(
                        onClick = { navController.navigate(Screen.SettingAgentLimits) },
                        leadingContent = { Icon(HugeIcons.Zap, null) },
                        headlineContent = { Text(stringResource(R.string.setting_page_agent_limits)) },
                        supportingContent = { Text(stringResource(R.string.setting_page_agent_limits_desc)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingToolApprovals) },
                        leadingContent = { Icon(HugeIcons.Tick01, null) },
                        headlineContent = { Text(stringResource(R.string.setting_page_tool_approvals)) },
                        supportingContent = { Text(stringResource(R.string.setting_page_tool_approvals_desc)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingSubAgents) },
                        leadingContent = { Icon(HugeIcons.Robot01, null) },
                        headlineContent = { Text(stringResource(R.string.setting_page_sub_agents)) },
                        supportingContent = { Text(stringResource(R.string.setting_page_sub_agents_desc)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingWorkflows) },
                        leadingContent = { Icon(HugeIcons.Connect, null) },
                        headlineContent = { Text(stringResource(R.string.setting_page_workflows)) },
                        supportingContent = { Text(stringResource(R.string.setting_page_workflows_desc)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingScheduledJobs) },
                        leadingContent = { Icon(HugeIcons.Clock02, null) },
                        headlineContent = { Text(stringResource(R.string.setting_page_scheduled_jobs)) },
                        supportingContent = { Text(stringResource(R.string.setting_page_scheduled_jobs_desc)) },
                    )
                }
            }
        }
    }
}

@Composable
fun SettingToolsHubPage() {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val navController = LocalNavController.current

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.setting_page_cat_tools)) },
                navigationIcon = { BackButton() },
                scrollBehavior = scrollBehavior,
                colors = CustomColors.topBarColors,
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = CustomColors.topBarColors.containerColor,
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding + PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    item(
                        onClick = { navController.navigate(Screen.SettingBrowser) },
                        leadingContent = { Icon(HugeIcons.Earth, null) },
                        headlineContent = { Text(stringResource(R.string.setting_page_browser)) },
                        supportingContent = { Text(stringResource(R.string.setting_page_browser_desc)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingTermux) },
                        leadingContent = { Icon(HugeIcons.Console, null) },
                        headlineContent = { Text(stringResource(R.string.setting_page_termux)) },
                        supportingContent = { Text(stringResource(R.string.setting_page_termux_desc)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingShizuku) },
                        leadingContent = { Icon(HugeIcons.Console, null) },
                        headlineContent = { Text(stringResource(R.string.setting_page_shizuku)) },
                        supportingContent = { Text(stringResource(R.string.setting_page_shizuku_desc)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingWeb) },
                        leadingContent = { Icon(HugeIcons.ServerStack01, null) },
                        headlineContent = { Text(stringResource(R.string.setting_page_web_server)) },
                        supportingContent = { Text(stringResource(R.string.setting_page_web_server_desc)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingTelegram) },
                        leadingContent = { Icon(HugeIcons.Telegram, null) },
                        headlineContent = { Text(stringResource(R.string.setting_page_telegram)) },
                        supportingContent = { Text(stringResource(R.string.setting_page_telegram_desc)) },
                    )
                }
            }
        }
    }
}

@Composable
fun SettingDeviceHubPage() {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val navController = LocalNavController.current

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.setting_page_cat_device)) },
                navigationIcon = { BackButton() },
                scrollBehavior = scrollBehavior,
                colors = CustomColors.topBarColors,
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = CustomColors.topBarColors.containerColor,
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding + PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    item(
                        onClick = { navController.navigate(Screen.SettingPermissions) },
                        leadingContent = { Icon(HugeIcons.Shield01, null) },
                        headlineContent = { Text(stringResource(R.string.setting_page_permissions)) },
                        supportingContent = { Text(stringResource(R.string.setting_page_permissions_desc)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingAccessibility) },
                        leadingContent = { Icon(HugeIcons.SmartPhone01, null) },
                        headlineContent = { Text(stringResource(R.string.setting_page_accessibility)) },
                        supportingContent = { Text(stringResource(R.string.setting_page_accessibility_desc)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingNotifications) },
                        leadingContent = { Icon(HugeIcons.Alert01, null) },
                        headlineContent = { Text(stringResource(R.string.setting_page_notifications)) },
                        supportingContent = { Text(stringResource(R.string.setting_page_notifications_desc)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingDoctor) },
                        leadingContent = { Icon(HugeIcons.Wrench01, null) },
                        headlineContent = { Text(stringResource(R.string.setting_page_doctor)) },
                        supportingContent = { Text(stringResource(R.string.setting_page_doctor_desc)) },
                    )
                }
            }
        }
    }
}
