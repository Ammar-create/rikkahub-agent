package me.rerere.rikkahub.ui.components.ai

import androidx.compose.ui.graphics.vector.ImageVector
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.AiBrain01
import me.rerere.hugeicons.stroke.AiMagic
import me.rerere.hugeicons.stroke.ArrowDownDouble
import me.rerere.hugeicons.stroke.ArrowTurnBackward
import me.rerere.hugeicons.stroke.BubbleChatQuestion
import me.rerere.hugeicons.stroke.Bug01
import me.rerere.hugeicons.stroke.ChartColumn
import me.rerere.hugeicons.stroke.CheckmarkCircle02
import me.rerere.hugeicons.stroke.Clean
import me.rerere.hugeicons.stroke.Clock02
import me.rerere.hugeicons.stroke.Code
import me.rerere.hugeicons.stroke.Connect
import me.rerere.hugeicons.stroke.FileEdit
import me.rerere.hugeicons.stroke.FileScript
import me.rerere.hugeicons.stroke.Idea01
import me.rerere.hugeicons.stroke.Puzzle
import me.rerere.hugeicons.stroke.Robot01
import me.rerere.hugeicons.stroke.Wrench01
import me.rerere.hugeicons.stroke.Zap

val ACTION_ICON_KEYS: List<String> = listOf(
    "goal",
    "grill",
    "plan",
    "swarm",
    "btw",
    "mode",
    "skill",
    "learn",
    "compact",
    "schedule",
    "loop",
    "review",
    "simplify",
    "init",
    "context",
    "custom",
)

fun actionIconForKey(key: String): ImageVector = when (key.lowercase()) {
    "goal" -> HugeIcons.CheckmarkCircle02
    "grill" -> HugeIcons.BubbleChatQuestion
    "plan" -> HugeIcons.FileEdit
    "swarm" -> HugeIcons.Connect
    "btw" -> HugeIcons.AiBrain01
    "mode" -> HugeIcons.AiMagic
    "skill" -> HugeIcons.Code
    "learn" -> HugeIcons.Idea01
    "compact" -> HugeIcons.ArrowDownDouble
    "schedule" -> HugeIcons.Clock02
    "loop" -> HugeIcons.ArrowTurnBackward
    "review" -> HugeIcons.Bug01
    "simplify" -> HugeIcons.Clean
    "init" -> HugeIcons.FileScript
    "context" -> HugeIcons.ChartColumn
    "robot" -> HugeIcons.Robot01
    "puzzle" -> HugeIcons.Puzzle
    "wrench" -> HugeIcons.Wrench01
    else -> HugeIcons.Zap
}
