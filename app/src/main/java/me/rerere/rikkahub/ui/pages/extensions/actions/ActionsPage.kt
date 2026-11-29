package me.rerere.rikkahub.ui.pages.extensions.actions

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Add01
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.Edit02
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.actions.ActionKind
import me.rerere.rikkahub.data.actions.ActionRepository
import me.rerere.rikkahub.data.actions.AgentAction
import me.rerere.rikkahub.data.actions.AgentMode
import me.rerere.rikkahub.ui.components.ai.ACTION_ICON_KEYS
import me.rerere.rikkahub.ui.components.ai.actionIconForKey
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.utils.plus
import org.koin.compose.koinInject
import java.util.UUID

/**
 * Extensions -> Actions manager. Lets the user create custom `/` Actions and edit or
 * enable/disable any built-in Action (with one-tap reset to defaults).
 */
@Composable
fun ActionsPage() {
    val repo: ActionRepository = koinInject()
    val allActions by repo.actions.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val scope = rememberCoroutineScope()

    val customActions = remember(allActions) { allActions.filter { !it.isBuiltIn } }
    val builtInActions = remember(allActions) { allActions.filter { it.isBuiltIn } }

    var editingAction by remember { mutableStateOf<AgentAction?>(null) }

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.extensions_page_actions)) },
                navigationIcon = { BackButton() },
                scrollBehavior = scrollBehavior,
                colors = CustomColors.topBarColors,
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingAction = AgentAction(
                        id = "custom_${UUID.randomUUID()}",
                        trigger = "",
                        description = "",
                        iconKey = "custom",
                        kind = ActionKind.PROMPT,
                        promptTemplate = "",
                        isBuiltIn = false,
                        enabled = true,
                    )
                },
            ) {
                Icon(HugeIcons.Add01, stringResource(R.string.actions_create_new))
            }
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = CustomColors.topBarColors.containerColor,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = innerPadding + PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item("customActions") {
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    title = { Text(stringResource(R.string.actions_section_custom)) },
                ) {
                    if (customActions.isEmpty()) {
                        item(
                            headlineContent = { Text(stringResource(R.string.actions_custom_empty)) },
                            supportingContent = { Text(stringResource(R.string.actions_custom_empty_desc)) },
                        )
                    } else {
                        customActions.forEach { action ->
                            item(
                                onClick = { editingAction = action },
                                leadingContent = {
                                    Icon(actionIconForKey(action.iconKey), null)
                                },
                                headlineContent = { Text("/${action.trigger}") },
                                supportingContent = { Text(action.description) },
                                trailingContent = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Switch(
                                            checked = action.enabled,
                                            onCheckedChange = { checked ->
                                                scope.launch { repo.saveAction(action.copy(enabled = checked)) }
                                            },
                                        )
                                        IconButton(onClick = {
                                            scope.launch { repo.deleteCustomAction(action.id) }
                                        }) {
                                            Icon(
                                                imageVector = HugeIcons.Delete01,
                                                contentDescription = stringResource(R.string.actions_delete),
                                            )
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }

            item("builtInActions") {
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    title = { Text(stringResource(R.string.actions_section_builtin)) },
                ) {
                    builtInActions.forEach { action ->
                        val customized = repo.isBuiltInCustomized(action.id)
                        item(
                            onClick = { editingAction = action },
                            leadingContent = {
                                Icon(actionIconForKey(action.iconKey), null)
                            },
                            headlineContent = {
                                Text(
                                    text = if (customized) "/${action.trigger} *" else "/${action.trigger}",
                                )
                            },
                            supportingContent = { Text(action.description) },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { editingAction = action }) {
                                        Icon(
                                            imageVector = HugeIcons.Edit02,
                                            contentDescription = stringResource(R.string.actions_edit),
                                        )
                                    }
                                    Switch(
                                        checked = action.enabled,
                                        onCheckedChange = { checked ->
                                            scope.launch { repo.saveAction(action.copy(enabled = checked)) }
                                        },
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    editingAction?.let { target ->
        ActionEditorDialog(
            initial = target,
            isCustomizedBuiltIn = target.isBuiltIn && repo.isBuiltInCustomized(target.id),
            onDismiss = { editingAction = null },
            onSave = { updated ->
                scope.launch { repo.saveAction(updated) }
                editingAction = null
            },
            onReset = if (target.isBuiltIn) {
                {
                    scope.launch { repo.resetBuiltInAction(target.id) }
                    editingAction = null
                }
            } else null,
        )
    }
}

@Composable
private fun ActionEditorDialog(
    initial: AgentAction,
    isCustomizedBuiltIn: Boolean,
    onDismiss: () -> Unit,
    onSave: (AgentAction) -> Unit,
    onReset: (() -> Unit)?,
) {
    var trigger by remember(initial.id) { mutableStateOf(initial.trigger) }
    var description by remember(initial.id) { mutableStateOf(initial.description) }
    var promptTemplate by remember(initial.id) { mutableStateOf(initial.promptTemplate) }
    var iconKey by remember(initial.id) { mutableStateOf(initial.iconKey) }
    var targetMode by remember(initial.id) { mutableStateOf(initial.targetMode) }

    val canEditPrompt = initial.kind != ActionKind.MODE_PICKER &&
        initial.kind != ActionKind.SKILL_PICKER &&
        initial.kind != ActionKind.CONTEXT

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initial.trigger.isBlank()) {
                    stringResource(R.string.actions_create_new)
                } else {
                    stringResource(R.string.actions_edit_title, initial.trigger)
                }
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = trigger,
                    onValueChange = { trigger = it.removePrefix("/") },
                    label = { Text(stringResource(R.string.actions_field_trigger)) },
                    prefix = { Text("/") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(R.string.actions_field_description)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.actions_field_icon),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ACTION_ICON_KEYS.forEach { key ->
                        FilterChip(
                            selected = iconKey == key,
                            onClick = { iconKey = key },
                            label = {
                                Icon(
                                    imageVector = actionIconForKey(key),
                                    contentDescription = key,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        )
                    }
                }
                if (canEditPrompt) {
                    OutlinedTextField(
                        value = promptTemplate,
                        onValueChange = { promptTemplate = it },
                        label = { Text(stringResource(R.string.actions_field_prompt)) },
                        supportingText = { Text(stringResource(R.string.actions_field_prompt_hint)) },
                        minLines = 3,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(R.string.actions_field_target_mode),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = targetMode == null,
                            onClick = { targetMode = null },
                            label = { Text(stringResource(R.string.actions_target_mode_none)) },
                        )
                        AgentMode.entries.forEach { mode ->
                            FilterChip(
                                selected = targetMode == mode.id,
                                onClick = { targetMode = mode.id },
                                label = { Text(mode.label) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = trigger.isNotBlank(),
                onClick = {
                    onSave(
                        initial.copy(
                            trigger = trigger,
                            description = description,
                            promptTemplate = promptTemplate,
                            iconKey = iconKey,
                            targetMode = targetMode,
                        )
                    )
                },
            ) {
                Text(stringResource(R.string.common_save))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isCustomizedBuiltIn && onReset != null) {
                    TextButton(onClick = onReset) {
                        Text(stringResource(R.string.actions_reset_default))
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        },
    )
}
