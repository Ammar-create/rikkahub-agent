package me.rerere.rikkahub.ui.components.ai

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.AiMagic
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowLeft01
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.CheckmarkCircle02
import me.rerere.hugeicons.stroke.Code
import me.rerere.hugeicons.stroke.FileEdit
import me.rerere.hugeicons.stroke.Wrench01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.actions.AgentAction
import me.rerere.rikkahub.data.actions.AgentMode
import me.rerere.rikkahub.data.actions.SelectedComposerBadge
import me.rerere.rikkahub.data.files.SkillMetadata
import me.rerere.rikkahub.utils.formatNumber

data class ActionSubCommand(
    val id: String,
    val label: String,
    val description: String,
    val iconKey: String,
    /** When true, selecting locks a badge + waits for args; when false, fires immediately. */
    val expectsArgs: Boolean = false,
)

sealed interface ActionPopupMode {
    data object Root : ActionPopupMode
    data object ModeSubMenu : ActionPopupMode
    data object SkillSubMenu : ActionPopupMode
    data class SubCommandMenu(
        val parentTrigger: String,
        val title: String,
        val items: List<ActionSubCommand>,
    ) : ActionPopupMode
}

fun subCommandsForTrigger(trigger: String): Pair<String, List<ActionSubCommand>>? = when (trigger.lowercase()) {
    "swarm", "teamwork" -> "Swarm" to listOf(
        ActionSubCommand("run", "run", "Launch a multi-agent swarm on a project task", "swarm", expectsArgs = true),
        ActionSubCommand("board", "board", "Open the live Swarm Dashboard", "context", expectsArgs = false),
        ActionSubCommand("config", "config", "Configure Orchestrator & Worker models", "mode", expectsArgs = false),
        ActionSubCommand("stop", "stop", "Stop all active swarm workers", "custom", expectsArgs = false),
    )
    "goal" -> "Goal" to listOf(
        ActionSubCommand("set", "set", "Start an autonomous goal loop until verified complete", "goal", expectsArgs = true),
        ActionSubCommand("status", "status", "Inspect active goal progress", "context", expectsArgs = false),
        ActionSubCommand("clear", "clear", "Stop and clear the active goal", "custom", expectsArgs = false),
    )
    "loop" -> "Loop" to listOf(
        ActionSubCommand("start", "start", "Repeat a prompt on an interval (e.g. 5m check build)", "loop", expectsArgs = true),
        ActionSubCommand("clear", "clear", "Stop the active session loop", "custom", expectsArgs = false),
    )
    "artifacts", "artifact" -> "Artifacts Vault" to listOf(
        ActionSubCommand("all", "all", "Open all generated artifacts for this chat", "init", expectsArgs = false),
        ActionSubCommand("plan", "plans", "View saved implementation plans", "plan", expectsArgs = false),
        ActionSubCommand("walkthrough", "walkthroughs", "View generated walkthroughs", "learn", expectsArgs = false),
        ActionSubCommand("guide", "guides", "View saved guides & reports", "skill", expectsArgs = false),
    )
    "plan" -> "Plan Mode" to listOf(
        ActionSubCommand("start", "start", "Switch to Plan mode and draft an implementation plan", "plan", expectsArgs = true),
        ActionSubCommand("view", "view", "Re-open the latest submitted plan in this chat", "init", expectsArgs = false),
    )
    else -> null
}

/**
 * Antigravity-style compact dark rounded `/` Actions popup anchored directly above the composer.
 *
 * Each row is a crisp single-line layout: `[16dp icon]  bold-name  muted-description`, with a
 * subtle rounded highlight pill on the top/active item, plus in-place nested sub-menus for
 * `/mode` (Auto / Plan / Build) and `/skill` (installed skills).
 */
@Composable
fun AntigravityActionPopup(
    popupMode: ActionPopupMode,
    query: String,
    actions: List<AgentAction>,
    skills: List<SkillMetadata>,
    currentAgentMode: AgentMode,
    onActionClick: (AgentAction) -> Unit,
    onSelectMode: (AgentMode) -> Unit,
    onSelectSkill: (SkillMetadata) -> Unit,
    onSelectSubCommand: (parentTrigger: String, sub: ActionSubCommand) -> Unit = { _, _ -> },
    onBackToRoot: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val highlightColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 310.dp),
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 3.dp,
        border = BorderStroke(1.dp, borderColor),
        color = containerColor,
    ) {
        AnimatedContent(
            targetState = popupMode,
            transitionSpec = {
                val enteringSub = targetState !is ActionPopupMode.Root
                val dir = if (enteringSub) 1 else -1
                (slideInHorizontally(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    )
                ) { it / 5 * dir } + fadeIn()) togetherWith
                    (slideOutHorizontally { -it / 5 * dir } + fadeOut())
            },
            label = "action_popup_submenu",
        ) { modeState ->
        when (modeState) {
            ActionPopupMode.Root -> {
                val filtered = remember(actions, query) {
                    actions.filter { it.enabled && it.matchesQuery(query) }
                }
                if (filtered.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.actions_no_match),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        itemsIndexed(
                            items = filtered,
                            key = { _, action -> action.id },
                        ) { index, action ->
                            val isHighlighted = index == 0
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isHighlighted) highlightColor else Color.Transparent)
                                    .clickable { onActionClick(action) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = actionIconForKey(action.iconKey),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = if (isHighlighted) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = action.trigger,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = action.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            ActionPopupMode.ModeSubMenu -> {
                val filteredModes = remember(query) {
                    val q = query.trim().lowercase()
                    AgentMode.entries.filter {
                        q.isEmpty() || it.id.contains(q) || it.label.lowercase().contains(q) ||
                            it.description.lowercase().contains(q)
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    SubMenuHeader(
                        title = stringResource(R.string.actions_mode_submenu_title),
                        onBack = onBackToRoot,
                    )
                    filteredModes.forEachIndexed { index, mode ->
                        val isSelected = mode == currentAgentMode
                        val isHighlighted = isSelected || index == 0
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isHighlighted) highlightColor else Color.Transparent)
                                .clickable { onSelectMode(mode) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = modeIcon(mode),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = mode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (isSelected) {
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    imageVector = HugeIcons.CheckmarkCircle02,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            ActionPopupMode.SkillSubMenu -> {
                val filteredSkills = remember(skills, query) {
                    val q = query.trim().lowercase()
                    skills.filter {
                        q.isEmpty() || it.name.lowercase().contains(q) ||
                            it.description.lowercase().contains(q)
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    SubMenuHeader(
                        title = stringResource(R.string.actions_skill_submenu_title),
                        onBack = onBackToRoot,
                    )
                    if (filteredSkills.isEmpty()) {
                        Text(
                            text = stringResource(R.string.actions_no_skills_installed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 240.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            itemsIndexed(
                                items = filteredSkills,
                                key = { _, skill -> skill.name },
                            ) { index, skill ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (index == 0) highlightColor else Color.Transparent)
                                        .clickable { onSelectSkill(skill) }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = HugeIcons.Code,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = skill.name,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                    if (skill.description.isNotBlank()) {
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = skill.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            is ActionPopupMode.SubCommandMenu -> {
                val filteredSubs = remember(modeState.items, query) {
                    val q = query.trim().lowercase()
                    modeState.items.filter {
                        q.isEmpty() || it.label.lowercase().contains(q) ||
                            it.description.lowercase().contains(q)
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    SubMenuHeader(
                        title = modeState.title,
                        onBack = onBackToRoot,
                    )
                    filteredSubs.forEachIndexed { index, sub ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (index == 0) highlightColor else Color.Transparent)
                                .clickable { onSelectSubCommand(modeState.parentTrigger, sub) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = actionIconForKey(sub.iconKey),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = sub.label,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = sub.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun SubMenuHeader(
    title: String,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onBack() }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = HugeIcons.ArrowLeft01,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Antigravity-style inline `[icon] label` badge rendered at the top-left of the composer
 * once an action or skill is selected (matching Screenshot 2).
 */
@Composable
fun InlineActionBadge(
    badge: SelectedComposerBadge,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.75f))
            .clickable { onRemove() }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = if (badge.isSkill) HugeIcons.Code else actionIconForKey(badge.iconKey),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = badge.label,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Icon(
            imageVector = HugeIcons.Cancel01,
            contentDescription = stringResource(R.string.actions_remove_badge),
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        )
    }
}

/**
 * Native bare icon button for Agent Mode (Auto / Plan / Build) matching the exact size,
 * rhythm, and tint language of Search, Thinking, and Model buttons in the composer bar.
 */
@Composable
fun ComposerModeIconButton(
    mode: AgentMode,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isActive = mode != AgentMode.AUTO || expanded
    IconButton(
        onClick = onClick,
        modifier = modifier,
    ) {
        Icon(
            imageVector = modeIcon(mode),
            contentDescription = mode.label,
            tint = if (isActive) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

/**
 * Spring-friendly floating Mode Picker card docked above the composer, sharing the exact
 * visual language of `/` Actions and `@` File Mention popups instead of a plain DropdownMenu.
 */
@Composable
fun FloatingModePickerCard(
    currentMode: AgentMode,
    onSelectMode: (AgentMode) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val highlightColor = MaterialTheme.colorScheme.surfaceContainerHighest
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 4.dp),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(R.string.actions_mode_picker_title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
            AgentMode.entries.forEach { option ->
                val selected = option == currentMode
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) highlightColor else Color.Transparent)
                        .clickable {
                            onSelectMode(option)
                            onDismiss()
                        }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = modeIcon(option),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = option.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (selected) {
                        Icon(
                            imageVector = HugeIcons.CheckmarkCircle02,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Legacy persistent Mode Pill kept for backward compatibility.
 */
@Composable
fun ComposerModePill(
    mode: AgentMode,
    onSelectMode: (AgentMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val isPlan = mode == AgentMode.PLAN
    val isBuild = mode == AgentMode.BUILD
    val pillBg = when {
        isPlan -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f)
        isBuild -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
        else -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.75f)
    }
    val pillFg = when {
        isPlan -> MaterialTheme.colorScheme.onSecondaryContainer
        isBuild -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(pillBg)
                .clickable { expanded = true }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = modeIcon(mode),
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = pillFg,
            )
            Text(
                text = mode.label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = pillFg,
                maxLines = 1,
            )
            Icon(
                imageVector = HugeIcons.ArrowDown01,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = pillFg.copy(alpha = 0.8f),
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            AgentMode.entries.forEach { option ->
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = modeIcon(option),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = if (option == mode) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    text = {
                        Column {
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (option == mode) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                            )
                            Text(
                                text = option.description,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    trailingIcon = if (option == mode) {
                        {
                            Icon(
                                imageVector = HugeIcons.CheckmarkCircle02,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else null,
                    onClick = {
                        expanded = false
                        onSelectMode(option)
                    },
                )
            }
        }
    }
}

private fun modeIcon(mode: AgentMode) = when (mode) {
    AgentMode.AUTO -> HugeIcons.AiMagic
    AgentMode.PLAN -> HugeIcons.FileEdit
    AgentMode.BUILD -> HugeIcons.Wrench01
}

/**
 * Instant zero-token context breakdown dialog triggered by `/context`.
 */
@Composable
fun ContextBreakdownDialog(
    messages: List<UIMessage>,
    agentMode: AgentMode,
    onDismiss: () -> Unit,
) {
    val stats = remember(messages) {
        var userChars = 0L
        var assistantChars = 0L
        var reasoningChars = 0L
        var toolChars = 0L
        var toolCalls = 0
        messages.forEach { msg ->
            msg.parts.forEach { part ->
                when (part) {
                    is UIMessagePart.Text -> {
                        if (msg.role.name.equals("USER", ignoreCase = true)) {
                            userChars += part.text.length
                        } else {
                            assistantChars += part.text.length
                        }
                    }
                    is UIMessagePart.Reasoning -> {
                        reasoningChars += part.reasoning.length
                    }
                    is UIMessagePart.Tool -> {
                        toolCalls++
                        toolChars += part.input.length
                        part.output.forEach { out ->
                            if (out is UIMessagePart.Text) toolChars += out.text.length
                        }
                    }
                    else -> {}
                }
            }
        }
        val latestUsage = messages.asReversed().firstOrNull { it.usage != null }?.usage
        val estUser = userChars / 4L
        val estAssistant = assistantChars / 4L
        val estReasoning = reasoningChars / 4L
        val estTool = toolChars / 4L
        val estVisibleTotal = estUser + estAssistant + estReasoning + estTool
        val reportedPrompt = latestUsage?.promptTokens?.takeIf { it > 0 }?.toLong()
        val reportedCached = latestUsage?.cachedTokens?.takeIf { it > 0 }?.toLong() ?: 0L
        val reportedCompletion = latestUsage?.completionTokens?.takeIf { it > 0 }?.toLong()
        val estOverhead = reportedPrompt?.let { (it - estVisibleTotal).coerceAtLeast(0L) }

        ContextStats(
            messageCount = messages.size,
            toolCallCount = toolCalls,
            estUserTokens = estUser,
            estAssistantTokens = estAssistant,
            estReasoningTokens = estReasoning,
            estToolTokens = estTool,
            estVisibleTotalTokens = estVisibleTotal,
            reportedPromptTokens = reportedPrompt,
            reportedCachedTokens = reportedCached,
            reportedCompletionTokens = reportedCompletion,
            estSystemAndSchemaTokens = estOverhead,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.actions_context_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.actions_context_mode_row, agentMode.label),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.actions_context_messages_row, stats.messageCount, stats.toolCallCount),
                    style = MaterialTheme.typography.bodyMedium,
                )
                stats.reportedPromptTokens?.let { promptTokens ->
                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                    Text(
                        text = stringResource(
                            R.string.actions_context_provider_prompt,
                            promptTokens.toInt().formatNumber(),
                        ),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (stats.reportedCachedTokens > 0L && promptTokens > 0L) {
                        val hit = stats.reportedCachedTokens.coerceAtMost(promptTokens)
                        val miss = promptTokens - hit
                        val rate = (hit * 100L / promptTokens).toInt()
                        Text(
                            text = stringResource(
                                R.string.actions_context_provider_cache,
                                hit.toInt().formatNumber(),
                                miss.toInt().formatNumber(),
                                rate,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    stats.reportedCompletionTokens?.let { compTokens ->
                        Text(
                            text = stringResource(
                                R.string.actions_context_provider_completion,
                                compTokens.toInt().formatNumber(),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                Text(
                    text = stringResource(R.string.actions_context_user_tokens, stats.estUserTokens),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.actions_context_assistant_tokens, stats.estAssistantTokens),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.actions_context_reasoning_tokens, stats.estReasoningTokens),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.actions_context_tool_tokens, stats.estToolTokens),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                stats.estSystemAndSchemaTokens?.takeIf { it > 0L }?.let { overhead ->
                    Text(
                        text = stringResource(R.string.actions_context_system_overhead, overhead),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = stringResource(R.string.actions_context_total_tokens, stats.estVisibleTotalTokens),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.actions_close))
            }
        },
    )
}

private data class ContextStats(
    val messageCount: Int,
    val toolCallCount: Int,
    val estUserTokens: Long,
    val estAssistantTokens: Long,
    val estReasoningTokens: Long,
    val estToolTokens: Long,
    val estVisibleTotalTokens: Long,
    val reportedPromptTokens: Long?,
    val reportedCachedTokens: Long,
    val reportedCompletionTokens: Long?,
    val estSystemAndSchemaTokens: Long?,
)
