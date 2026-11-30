package me.rerere.rikkahub.ui.components.message

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessagePart
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowUp01
import me.rerere.hugeicons.stroke.CheckmarkCircle02
import me.rerere.hugeicons.stroke.FileEdit
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.components.message.tools.extractStreamingJsonString
import me.rerere.rikkahub.ui.components.richtext.MarkdownBlock
import me.rerere.rikkahub.ui.components.ui.ChainOfThoughtScope
import me.rerere.rikkahub.ui.components.ui.DotLoading
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.modifier.shimmer

private data class ParsedPlanPayload(
    val title: String,
    val summary: String,
    val planMarkdown: String,
    val steps: List<String>,
)

private fun parsePlanDecision(answerRaw: String?): Pair<String?, String?> {
    if (answerRaw.isNullOrBlank()) return null to null
    return runCatching {
        val obj = Json.parseToJsonElement(answerRaw).jsonObject
        val decision = obj["decision"]?.jsonPrimitive?.contentOrNull
        val feedback = obj["feedback"]?.jsonPrimitive?.contentOrNull
        decision to feedback
    }.getOrDefault(null to null)
}

/**
 * Antigravity-inspired interactive Plan Mode card styled with RikkaHub's native
 * [MaterialTheme.colorScheme], featuring a left-accented editorial summary callout,
 * spring-animated inline revision drawer, and a draggable/expandable full-screen
 * Markdown Plan Viewer sheet with proper IME keyboard inset handling.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChainOfThoughtScope.PlanApprovalToolStep(
    tool: UIMessagePart.Tool,
    loading: Boolean,
    onToolAnswer: ((toolCallId: String, answer: String) -> Unit)?,
) {
    val isPending = tool.isPending
    val answeredState = tool.approvalState as? ToolApprovalState.Answered
    val (decision, feedbackText) = remember(answeredState?.answer) {
        parsePlanDecision(answeredState?.answer)
    }

    val plan = remember(tool.input) {
        runCatching {
            val obj = Json.parseToJsonElement(tool.input).jsonObject
            ParsedPlanPayload(
                title = obj["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: "Implementation Plan",
                summary = obj["summary"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                planMarkdown = obj["plan_markdown"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                steps = obj["steps"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList(),
            )
        }.getOrElse {
            val streamTitle = extractStreamingJsonString(tool.input, "title", maxLines = 1)
                ?.takeIf { it.isNotBlank() } ?: "Implementation Plan"
            val streamSummary = extractStreamingJsonString(tool.input, "summary", maxLines = 6).orEmpty()
            val streamMd = extractStreamingJsonString(tool.input, "plan_markdown", maxLines = 10).orEmpty()
            ParsedPlanPayload(
                title = streamTitle,
                summary = streamSummary,
                planMarkdown = streamMd,
                steps = emptyList(),
            )
        }
    }

    val autoCollapse = LocalSettings.current.displaySetting.autoCollapseCompletedCards
    var expanded by remember { mutableStateOf(isPending || !autoCollapse) }
    LaunchedEffect(isPending, decision, autoCollapse) {
        if (!isPending && autoCollapse) {
            expanded = false
        }
    }
    var showFullPlanSheet by remember { mutableStateOf(false) }
    var showInlineRevise by remember { mutableStateOf(false) }
    var revisionInput by remember { mutableStateOf("") }

    fun submitDecision(decisionValue: String, feedback: String? = null, switchToBuild: Boolean = false) {
        if (onToolAnswer == null) return
        val payload = buildJsonObject {
            put("decision", decisionValue)
            if (switchToBuild) put("switch_to_build", true)
            if (!feedback.isNullOrBlank()) put("feedback", feedback.trim())
        }
        onToolAnswer(tool.toolCallId, payload.toString())
    }

    ControlledChainOfThoughtStep(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        icon = {
            if (loading) {
                DotLoading(size = 10.dp)
            } else {
                Icon(
                    imageVector = if (decision == "approved") HugeIcons.CheckmarkCircle02 else HugeIcons.FileEdit,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (decision == "approved") {
                        MaterialTheme.colorScheme.primary
                    } else {
                        LocalContentColor.current.copy(alpha = 0.75f)
                    },
                )
            }
        },
        label = {
            Text(
                text = plan.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.shimmer(isLoading = loading),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        content = {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isPending) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f)
                    },
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Editorial header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.plan_card_kicker),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = plan.title,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        PlanStatusBadge(isPending = isPending, decision = decision)
                    }

                    // Left-accented Antigravity-style callout strip for summary
                    if (plan.summary.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                            Text(
                                text = plan.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            )
                        }
                    }

                    if (plan.steps.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            plan.steps.take(3).forEachIndexed { idx, step ->
                                Text(
                                    text = "${idx + 1}. $step",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (plan.steps.size > 3) {
                                Text(
                                    text = stringResource(
                                        R.string.plan_card_more_steps,
                                        plan.steps.size - 3,
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }

                    if (!feedbackText.isNullOrBlank()) {
                        Text(
                            text = stringResource(R.string.plan_card_feedback_label, feedbackText),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(
                            onClick = { showFullPlanSheet = true },
                        ) {
                            Text(stringResource(R.string.plan_card_open_plan))
                        }

                        if (isPending && onToolAnswer != null) {
                            Button(
                                onClick = {
                                    submitDecision("approved", switchToBuild = true)
                                },
                            ) {
                                Text(stringResource(R.string.plan_card_approve_build))
                            }
                            TextButton(
                                onClick = { showInlineRevise = !showInlineRevise },
                            ) {
                                Text(stringResource(R.string.plan_card_revise))
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = isPending && showInlineRevise && onToolAnswer != null,
                        enter = expandVertically(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            )
                        ) + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = revisionInput,
                                onValueChange = { revisionInput = it },
                                placeholder = { Text(stringResource(R.string.plan_card_revise_hint)) },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TextButton(onClick = { showInlineRevise = false }) {
                                    Text(stringResource(R.string.common_cancel))
                                }
                                TextButton(
                                    enabled = revisionInput.isNotBlank(),
                                    onClick = {
                                        submitDecision("revise", feedback = revisionInput)
                                        showInlineRevise = false
                                    },
                                ) {
                                    Text(stringResource(R.string.plan_card_send_feedback))
                                }
                            }
                        }
                    }
                }
            }
        },
    )

    if (showFullPlanSheet) {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        var sheetFeedback by remember { mutableStateOf(revisionInput) }
        var showSheetFeedback by remember { mutableStateOf(false) }
        var isFullScreen by remember { mutableStateOf(false) }
        val targetHeightFraction by animateFloatAsState(
            targetValue = if (isFullScreen || showSheetFeedback) 0.94f else 0.62f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
            label = "plan_sheet_height",
        )

        ModalBottomSheet(
            onDismissRequest = { showFullPlanSheet = false },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(targetHeightFraction)
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Draggable header: swipe up to expand to full screen, swipe down to collapse to half screen
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            var dragDelta = 0f
                            detectVerticalDragGestures(
                                onDragStart = { dragDelta = 0f },
                                onVerticalDrag = { _, dragAmount ->
                                    dragDelta += dragAmount
                                },
                                onDragEnd = {
                                    if (dragDelta < -36f) {
                                        isFullScreen = true
                                    } else if (dragDelta > 48f && isFullScreen) {
                                        isFullScreen = false
                                    }
                                },
                            )
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.plan_card_kicker),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = plan.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    PlanStatusBadge(isPending = isPending, decision = decision)
                    IconButton(
                        onClick = { isFullScreen = !isFullScreen },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = if (isFullScreen) HugeIcons.ArrowDown01 else HugeIcons.ArrowUp01,
                            contentDescription = if (isFullScreen) "Collapse" else "Expand to full screen",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                HorizontalDivider()

                // Scrollable body takes remaining height so bottom buttons stay pinned cleanly above IME keyboard
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (plan.planMarkdown.isNotBlank()) {
                        MarkdownBlock(
                            content = plan.planMarkdown,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else if (plan.summary.isNotBlank()) {
                        Text(
                            text = plan.summary,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    if (plan.steps.isNotEmpty()) {
                        HorizontalDivider()
                        Text(
                            text = stringResource(R.string.plan_viewer_steps_header),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        plan.steps.forEachIndexed { idx, step ->
                            Text(
                                text = "${idx + 1}. $step",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }

                if (isPending && onToolAnswer != null) {
                    HorizontalDivider()
                    AnimatedVisibility(
                        visible = showSheetFeedback,
                        enter = expandVertically(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            )
                        ) + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = sheetFeedback,
                                onValueChange = { sheetFeedback = it },
                                placeholder = { Text(stringResource(R.string.plan_card_revise_hint)) },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(onClick = { showSheetFeedback = false }) {
                                    Text(stringResource(R.string.common_cancel))
                                }
                                Spacer(Modifier.width(6.dp))
                                Button(
                                    enabled = sheetFeedback.isNotBlank(),
                                    onClick = {
                                        submitDecision("revise", feedback = sheetFeedback)
                                        showFullPlanSheet = false
                                    },
                                ) {
                                    Text(stringResource(R.string.plan_card_send_feedback))
                                }
                            }
                        }
                    }
                    if (!showSheetFeedback) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = {
                                    submitDecision("rejected")
                                    showFullPlanSheet = false
                                },
                            ) {
                                Text(stringResource(R.string.plan_card_reject))
                            }
                            FilledTonalButton(
                                onClick = { showSheetFeedback = true },
                            ) {
                                Text(stringResource(R.string.plan_card_revise))
                            }
                            Spacer(Modifier.weight(1f))
                            Button(
                                onClick = {
                                    submitDecision("approved", switchToBuild = true)
                                    showFullPlanSheet = false
                                },
                            ) {
                                Text(stringResource(R.string.plan_card_approve_build))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanStatusBadge(
    isPending: Boolean,
    decision: String?,
) {
    val (labelRes, bgColor, fgColor) = when {
        isPending -> Triple(
            R.string.plan_status_awaiting,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
        )
        decision == "approved" -> Triple(
            R.string.plan_status_approved,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        decision == "revise" -> Triple(
            R.string.plan_status_revised,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
        )
        decision == "rejected" -> Triple(
            R.string.plan_status_rejected,
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
        else -> Triple(
            R.string.plan_status_reviewed,
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    Text(
        text = stringResource(labelRes),
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
        color = fgColor,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}
