package me.rerere.rikkahub.ui.pages.setting

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.preferences.TermuxDefaults
import me.rerere.rikkahub.data.preferences.TermuxPreferences
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.utils.plus
import org.koin.compose.koinInject

private val TURN_BUDGET_PRESETS_MIN = listOf(10L, 30L, 60L, 240L, 1440L)
private val MAX_STEPS_PRESETS = listOf(32, 100, 250, 1000, 5000)

/**
 * App-wide agent execution limits (wall-clock turn budget and max tool steps per turn).
 *
 * Moved out of Settings -> Termux because these limits govern every tool family (workspace
 * shell, background jobs, browser, MCP, sub-agents, Termux, Shizuku, etc.). Both limits
 * support Unlimited (stored as 0) as well as raised finite ceilings.
 */
@Composable
fun SettingAgentLimitsPage() {
    val prefs: TermuxPreferences = koinInject()
    val turnBudgetMs by prefs.turnBudgetFlow().collectAsStateWithLifecycle(
        initialValue = TermuxDefaults.DEFAULT_TURN_BUDGET_MS,
    )
    val maxToolSteps by prefs.maxToolStepsFlow().collectAsStateWithLifecycle(
        initialValue = TermuxDefaults.DEFAULT_MAX_TOOL_STEPS,
    )
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val scope = rememberCoroutineScope()

    val isTurnBudgetUnlimited = turnBudgetMs <= TermuxDefaults.UNLIMITED_TURN_BUDGET_MS
    val isMaxStepsUnlimited = maxToolSteps <= TermuxDefaults.UNLIMITED_MAX_TOOL_STEPS

    var lastFiniteTurnBudgetMs by remember {
        mutableLongStateOf(
            if (turnBudgetMs > 0L) turnBudgetMs else TermuxDefaults.DEFAULT_TURN_BUDGET_MS
        )
    }
    var lastFiniteMaxSteps by remember {
        mutableStateOf(
            if (maxToolSteps > 0) maxToolSteps else TermuxDefaults.DEFAULT_MAX_TOOL_STEPS
        )
    }
    LaunchedEffect(turnBudgetMs) {
        if (turnBudgetMs > 0L) lastFiniteTurnBudgetMs = turnBudgetMs
    }
    LaunchedEffect(maxToolSteps) {
        if (maxToolSteps > 0) lastFiniteMaxSteps = maxToolSteps
    }

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.setting_page_agent_limits)) },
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
            item("turnBudget") {
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    title = { Text(stringResource(R.string.setting_agent_limits_turn_budget_title)) },
                ) {
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_agent_limits_unlimited_turn_budget)) },
                        supportingContent = { Text(stringResource(R.string.setting_agent_limits_unlimited_turn_budget_desc)) },
                        trailingContent = {
                            Switch(
                                checked = isTurnBudgetUnlimited,
                                onCheckedChange = { unlimited ->
                                    scope.launch {
                                        if (unlimited) {
                                            prefs.setTurnBudgetMs(TermuxDefaults.UNLIMITED_TURN_BUDGET_MS)
                                        } else {
                                            prefs.setTurnBudgetMs(lastFiniteTurnBudgetMs)
                                        }
                                    }
                                },
                            )
                        },
                    )
                    if (!isTurnBudgetUnlimited) {
                        val currentMinutes = (turnBudgetMs / 60_000L).coerceAtLeast(1L)
                        item(
                            headlineContent = { Text(stringResource(R.string.setting_termux_turn_budget)) },
                            supportingContent = { Text(stringResource(R.string.setting_agent_limits_turn_budget_range_desc)) },
                            trailingContent = {
                                LimitNumberInput(
                                    currentValue = currentMinutes,
                                    unitLabel = stringResource(R.string.setting_termux_unit_minutes),
                                    onCommit = { mins ->
                                        scope.launch { prefs.setTurnBudgetMs(mins * 60_000L) }
                                    },
                                )
                            },
                        )
                        item(
                            headlineContent = {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    TURN_BUDGET_PRESETS_MIN.forEach { presetMin ->
                                        val label = if (presetMin >= 60L && presetMin % 60L == 0L) {
                                            "${presetMin / 60L}h"
                                        } else {
                                            "${presetMin}m"
                                        }
                                        FilterChip(
                                            selected = currentMinutes == presetMin,
                                            onClick = {
                                                scope.launch { prefs.setTurnBudgetMs(presetMin * 60_000L) }
                                            },
                                            label = { Text(label) },
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            }

            item("maxToolSteps") {
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    title = { Text(stringResource(R.string.setting_agent_limits_max_steps_title)) },
                ) {
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_agent_limits_unlimited_max_steps)) },
                        supportingContent = { Text(stringResource(R.string.setting_agent_limits_unlimited_max_steps_desc)) },
                        trailingContent = {
                            Switch(
                                checked = isMaxStepsUnlimited,
                                onCheckedChange = { unlimited ->
                                    scope.launch {
                                        if (unlimited) {
                                            prefs.setMaxToolSteps(TermuxDefaults.UNLIMITED_MAX_TOOL_STEPS)
                                        } else {
                                            prefs.setMaxToolSteps(lastFiniteMaxSteps)
                                        }
                                    }
                                },
                            )
                        },
                    )
                    if (!isMaxStepsUnlimited) {
                        item(
                            headlineContent = { Text(stringResource(R.string.setting_termux_max_tool_steps)) },
                            supportingContent = { Text(stringResource(R.string.setting_agent_limits_max_steps_range_desc)) },
                            trailingContent = {
                                LimitNumberInput(
                                    currentValue = maxToolSteps.toLong(),
                                    unitLabel = stringResource(R.string.setting_termux_unit_steps),
                                    onCommit = { steps ->
                                        scope.launch { prefs.setMaxToolSteps(steps.toInt()) }
                                    },
                                )
                            },
                        )
                        item(
                            headlineContent = {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    MAX_STEPS_PRESETS.forEach { preset ->
                                        FilterChip(
                                            selected = maxToolSteps == preset,
                                            onClick = {
                                                scope.launch { prefs.setMaxToolSteps(preset) }
                                            },
                                            label = { Text(preset.toString()) },
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            }

            item("safetyNote") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.setting_agent_limits_safety_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun LimitNumberInput(
    currentValue: Long,
    unitLabel: String,
    onCommit: (Long) -> Unit,
) {
    var text by remember(currentValue) { mutableStateOf(currentValue.toString()) }
    val focusManager = LocalFocusManager.current

    fun commit() {
        val parsed = text.trim().toLongOrNull()
        if (parsed != null && parsed > 0L) {
            onCommit(parsed)
        } else {
            text = currentValue.toString()
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = { raw -> text = raw.filter { it.isDigit() } },
            singleLine = true,
            modifier = Modifier
                .width(96.dp)
                .onFocusChanged { if (!it.isFocused) commit() },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = {
                commit()
                focusManager.clearFocus()
            }),
        )
        Text(
            text = unitLabel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
