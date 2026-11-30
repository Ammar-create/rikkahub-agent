package me.rerere.rikkahub.ui.components.ai

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.delay
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowLeft01
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.ArrowUp01
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Pause
import me.rerere.hugeicons.stroke.Play
import me.rerere.hugeicons.stroke.Settings03
import me.rerere.rikkahub.R
import me.rerere.rikkahub.swarm.SwarmMember
import me.rerere.rikkahub.swarm.SwarmMemberStatus
import me.rerere.rikkahub.swarm.SwarmPost
import me.rerere.rikkahub.swarm.SwarmRole
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.service.ChatService
import me.rerere.rikkahub.swarm.SwarmSessionState
import me.rerere.rikkahub.ui.components.richtext.MarkdownBlock
import org.koin.compose.koinInject
import kotlin.math.PI
import kotlin.uuid.Uuid
import kotlin.math.cos
import kotlin.math.sin

/**
 * Slim spring-animated Swarm pill/banner docked above the composer whenever a swarm exists,
 * matching Antigravity's amber bee `Open the Swarm UI` entry point while harmonizing with
 * RikkaHub's native [MaterialTheme.colorScheme].
 */
@Composable
fun SwarmLiveBanner(
    state: SwarmSessionState?,
    onOpenBoard: () -> Unit,
    onStopSwarm: () -> Unit,
    onHideBanner: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = state != null,
        enter = expandVertically(
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMediumLow,
            )
        ) + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier,
    ) {
        if (state != null) {
            val activeCount = state.members.count { it.status != SwarmMemberStatus.RETIRED }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 3.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onOpenBoard() },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (state.isLive) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    },
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PixelBeeAvatar(role = SwarmRole.COORDINATOR, size = 26.dp, isActive = state.isLive)
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = state.title,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Text(
                                text = if (state.isLive) stringResource(R.string.swarm_live_badge)
                                else stringResource(R.string.swarm_done_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (state.isLive) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = stringResource(
                                R.string.swarm_banner_subtitle,
                                activeCount,
                                state.posts.size,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    TextButton(onClick = onOpenBoard) {
                        Text(stringResource(R.string.swarm_open_ui))
                    }
                    if (state.isLive) {
                        TextButton(onClick = onStopSwarm) {
                            Text(
                                text = stringResource(R.string.goal_banner_stop),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    IconButton(
                        onClick = onHideBanner,
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = HugeIcons.Cancel01,
                            contentDescription = stringResource(R.string.actions_close),
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 3-Tab Antigravity Swarm Dashboard (`Board N` · `Members N` · `Graph`) with pixel-art
 * Honeybee avatars, searchable Board & Members feeds, collapsible RETIRED roster, and
 * an interactive Compose Canvas topology graph with animated flying honeybees & playback.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwarmDashboardSheet(
    state: SwarmSessionState,
    onStopSwarm: () -> Unit,
    onOpenConfig: () -> Unit,
    onOpenWorkerChat: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var selectedTab by remember { mutableIntStateOf(0) }
    var inspectingMember by remember { mutableStateOf<SwarmMember?>(null) }
    var isFullScreen by remember { mutableStateOf(false) }
    val sheetHeightFraction by animateFloatAsState(
        targetValue = if (isFullScreen) 0.95f else 0.70f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "swarm_sheet_height",
    )
    val activeMemberCount = state.members.count { it.status != SwarmMemberStatus.RETIRED }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(sheetHeightFraction)
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp)
                .padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Draggable Header: swipe up to expand to full screen, swipe down to collapse
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        var delta = 0f
                        detectVerticalDragGestures(
                            onDragStart = { delta = 0f },
                            onVerticalDrag = { _, dragAmount -> delta += dragAmount },
                            onDragEnd = {
                                if (delta < -36f) isFullScreen = true
                                else if (delta > 48f && isFullScreen) isFullScreen = false
                            },
                        )
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PixelBeeAvatar(role = SwarmRole.COORDINATOR, size = 28.dp)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (state.isLive) Color(0xFF34C759)
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                )
                        )
                        Text(
                            text = if (state.isLive) stringResource(R.string.swarm_live_badge)
                            else stringResource(R.string.swarm_done_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(
                    onClick = { isFullScreen = !isFullScreen },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = if (isFullScreen) HugeIcons.ArrowDown01 else HugeIcons.ArrowUp01,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = {
                    onDismiss()
                    onOpenConfig()
                }) {
                    Icon(
                        imageVector = HugeIcons.Settings03,
                        contentDescription = stringResource(R.string.swarm_config_models),
                    )
                }
                if (state.isLive) {
                    TextButton(onClick = onStopSwarm) {
                        Text(
                            text = stringResource(R.string.goal_banner_stop),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            // 3 Tabs: Board N · Members N · Graph
            SecondaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color.Transparent,
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("${stringResource(R.string.swarm_tab_board)} ${state.posts.size}") },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("${stringResource(R.string.swarm_tab_members)} $activeMemberCount") },
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text(stringResource(R.string.swarm_tab_graph)) },
                )
            }

            AnimatedContent(
                targetState = inspectingMember,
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
                label = "swarm_member_feed_nav",
            ) { activeMember ->
                if (activeMember != null) {
                    SwarmWorkerFeedView(
                        member = activeMember,
                        onBack = { inspectingMember = null },
                    )
                } else {
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            val dir = if (targetState > initialState) 1 else -1
                            (slideInHorizontally(
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessMediumLow,
                                )
                            ) { it / 5 * dir } + fadeIn()) togetherWith
                                (slideOutHorizontally { -it / 5 * dir } + fadeOut())
                        },
                        label = "swarm_tab_switch",
                    ) { tab ->
                        when (tab) {
                            0 -> SwarmBoardTab(state = state)
                            1 -> SwarmMembersTab(
                                state = state,
                                onSelectMember = { member ->
                                    val convId = member.conversationId
                                    if (member.name != "coordinator" && !convId.isNullOrBlank()) {
                                        if (onOpenWorkerChat != null) {
                                            onOpenWorkerChat(convId)
                                        } else {
                                            inspectingMember = member
                                        }
                                    }
                                },
                            )
                            else -> SwarmGraphTab(
                                state = state,
                                onSelectMember = { member ->
                                    val convId = member.conversationId
                                    if (member.name != "coordinator" && !convId.isNullOrBlank()) {
                                        if (onOpenWorkerChat != null) {
                                            onOpenWorkerChat(convId)
                                        } else {
                                            inspectingMember = member
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwarmBoardTab(state: SwarmSessionState) {
    var searchQuery by remember { mutableStateOf("") }
    val memberRoles = remember(state.members) {
        state.members.associate { it.name to it.role }
    }
    val filteredPosts = remember(state.posts, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) state.posts
        else state.posts.filter {
            it.sender.lowercase().contains(q) ||
                it.body.lowercase().contains(q) ||
                it.recipients.any { r -> r.lowercase().contains(q) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 260.dp, max = 460.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text(stringResource(R.string.swarm_search_board)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (filteredPosts.isEmpty()) {
            Text(
                text = stringResource(R.string.swarm_board_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 20.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filteredPosts, key = { it.id }) { post ->
                    SwarmBoardPostRow(
                        post = post,
                        role = memberRoles[post.sender] ?: SwarmRole.WORKER,
                        startedAtMs = state.startedAtMs,
                    )
                }
            }
        }
    }
}

@Composable
private fun SwarmBoardPostRow(
    post: SwarmPost,
    role: SwarmRole,
    startedAtMs: Long,
) {
    var expanded by remember(post.id) { mutableStateOf(post.body.length <= 260) }
    val elapsedSec = ((post.createdAtMs - startedAtMs).coerceAtLeast(0L) / 1_000L)
    val timeLabel = "%d:%02d".format(elapsedSec / 60, elapsedSec % 60)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            1.dp,
            if (post.isDoneMarker) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            PixelBeeAvatar(role = role, size = 26.dp)
            Spacer(Modifier.width(10.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "@${post.sender}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (post.recipients.isNotEmpty()) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "→ " + post.recipients.joinToString(" ") { "@$it" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    Text(
                        text = "#${post.id} · $timeLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Text(
                    text = post.body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (expanded) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (post.body.length > 260) {
                    Text(
                        text = if (expanded) stringResource(R.string.swarm_show_less)
                        else stringResource(R.string.swarm_show_more),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { expanded = !expanded },
                    )
                }
            }
        }
    }
}

@Composable
private fun SwarmMembersTab(
    state: SwarmSessionState,
    onSelectMember: (SwarmMember) -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    var showRetired by remember { mutableStateOf(true) }
    val q = searchQuery.trim().lowercase()

    val activeMembers = remember(state.members, q) {
        state.members.filter {
            it.status != SwarmMemberStatus.RETIRED &&
                (q.isEmpty() || it.name.contains(q) || it.role.label.lowercase().contains(q))
        }
    }
    val retiredMembers = remember(state.members, q) {
        state.members.filter {
            it.status == SwarmMemberStatus.RETIRED &&
                (q.isEmpty() || it.name.contains(q) || it.role.label.lowercase().contains(q))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 260.dp, max = 460.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text(stringResource(R.string.swarm_search_members)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(activeMembers, key = { it.name }) { member ->
                SwarmMemberCard(
                    member = member,
                    onClick = if (member.name != "coordinator" && !member.conversationId.isNullOrBlank()) {
                        { onSelectMember(member) }
                    } else null,
                )
            }
            if (retiredMembers.isNotEmpty()) {
                item("retired_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showRetired = !showRetired }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.swarm_retired_section, retiredMembers.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Icon(
                            imageVector = if (showRetired) HugeIcons.ArrowUp01 else HugeIcons.ArrowDown01,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (showRetired) {
                    items(retiredMembers, key = { "ret_${it.name}" }) { member ->
                        SwarmMemberCard(
                            member = member,
                            onClick = if (member.name != "coordinator" && !member.conversationId.isNullOrBlank()) {
                                { onSelectMember(member) }
                            } else null,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SwarmMemberCard(
    member: SwarmMember,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) Modifier.clip(RoundedCornerShape(12.dp)).clickable { onClick() }
                else Modifier
            ),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PixelBeeAvatar(role = member.role, size = 30.dp, isActive = member.status == SwarmMemberStatus.ACTIVE)
            Spacer(Modifier.width(10.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "@${member.name}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = member.role.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = member.lastPostPreview.ifBlank { member.brief },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = member.modelLabel ?: member.role.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                member.lastPostId?.let { id ->
                    Text(
                        text = "#$id",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (onClick != null) {
                Spacer(Modifier.width(4.dp))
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

@Composable
private fun SwarmWorkerFeedView(
    member: SwarmMember,
    onBack: () -> Unit,
) {
    val chatService: ChatService = koinInject()
    val conversationRepo: ConversationRepository = koinInject()
    val workerUuid = remember(member.conversationId) {
        member.conversationId?.let { runCatching { Uuid.parse(it) }.getOrNull() }
    }
    var persistedMessages by remember(workerUuid) { mutableStateOf<List<UIMessage>>(emptyList()) }

    LaunchedEffect(workerUuid) {
        val uuid = workerUuid ?: return@LaunchedEffect
        val stored = runCatching { conversationRepo.getConversationById(uuid) }.getOrNull()
        if (stored != null) {
            persistedMessages = stored.currentMessages
        }
    }

    val liveConversationState = workerUuid?.let { uuid ->
        chatService.getConversationFlow(uuid).collectAsState().value
    }
    val messages = liveConversationState?.currentMessages?.takeIf { it.isNotEmpty() } ?: persistedMessages

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 300.dp, max = 520.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = HugeIcons.ArrowLeft01,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(6.dp))
            PixelBeeAvatar(role = member.role, size = 24.dp)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "@${member.name} · ${member.role.label}",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = when (member.status) {
                        SwarmMemberStatus.ACTIVE -> stringResource(R.string.swarm_worker_status_live)
                        SwarmMemberStatus.SLEEPING -> stringResource(R.string.swarm_worker_status_sleeping)
                        SwarmMemberStatus.RETIRED -> stringResource(R.string.swarm_worker_status_archived)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (member.status == SwarmMemberStatus.ACTIVE) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }

        HorizontalDivider()

        if (messages.isEmpty()) {
            Text(
                text = stringResource(R.string.swarm_worker_feed_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 20.dp, horizontal = 4.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(messages, key = { it.id.toString() }) { msg ->
                    val isAssistant = msg.role == MessageRole.ASSISTANT
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = if (isAssistant) {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                        ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = if (isAssistant) "@${member.name}" else "Brief / Wake-up",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isAssistant) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            msg.parts.forEach { part ->
                                when (part) {
                                    is UIMessagePart.Tool -> {
                                        val toolStatus = if (part.isExecuted) "done" else "running…"
                                        Text(
                                            text = "⚙ ${part.toolName} ($toolStatus)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.secondary,
                                        )
                                    }
                                    is UIMessagePart.Reasoning -> {
                                        if (part.reasoning.isNotBlank()) {
                                            Text(
                                                text = "Thought: ${part.reasoning.take(220)}${if (part.reasoning.length > 220) "…" else ""}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    is UIMessagePart.Text -> {
                                        if (part.text.isNotBlank()) {
                                            if (isAssistant) {
                                                MarkdownBlock(
                                                    content = part.text,
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                            } else {
                                                Text(
                                                    text = part.text.take(320) + if (part.text.length > 320) "…" else "",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                    else -> {}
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
private fun SwarmGraphTab(
    state: SwarmSessionState,
    onSelectMember: (SwarmMember) -> Unit = {},
) {
    val totalPosts = state.posts.size
    var visibleCount by remember(totalPosts) { mutableIntStateOf(totalPosts) }
    var isPlaying by remember { mutableStateOf(false) }
    var hideInactive by remember { mutableStateOf(false) }
    var expandAll by remember { mutableStateOf(true) }
    var speedMultiplier by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(isPlaying, totalPosts, speedMultiplier) {
        if (!isPlaying || totalPosts == 0) return@LaunchedEffect
        if (visibleCount >= totalPosts) visibleCount = 1
        while (isPlaying && visibleCount < totalPosts) {
            delay((900L / speedMultiplier).toLong().coerceAtLeast(250L))
            visibleCount++
        }
        isPlaying = false
    }

    val visiblePosts = remember(state.posts, visibleCount) {
        state.posts.take(visibleCount.coerceIn(0, state.posts.size))
    }

    val displayedMembers = remember(state.members, visiblePosts, hideInactive) {
        if (!hideInactive) {
            state.members
        } else {
            val activeNames = visiblePosts.flatMap { listOf(it.sender) + it.recipients }.toSet()
            state.members.filter { it.name in activeNames || it.name == "coordinator" }
        }
    }

    // Continuous honeybee flight progress along the latest active edge
    val beeTransition = rememberInfiniteTransition(label = "bee_flight")
    val beeProgress by beeTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "bee_t",
    )

    val durationSec = if (state.posts.size >= 2) {
        ((state.posts.last().createdAtMs - state.startedAtMs).coerceAtLeast(0L) / 1_000L)
    } else 0L

    val edgeColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
    val activeEdgeColor = MaterialTheme.colorScheme.primary
    val nodeBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val nodeStroke = MaterialTheme.colorScheme.outlineVariant
    val activeDotColor = Color(0xFF34C759)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 280.dp, max = 460.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Playback bar matching Screenshot 2
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = {
                    isPlaying = false
                    visibleCount = (visibleCount - 1).coerceAtLeast(0)
                },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(HugeIcons.ArrowLeft01, null, modifier = Modifier.size(16.dp))
            }
            IconButton(
                onClick = { isPlaying = !isPlaying },
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = if (isPlaying) HugeIcons.Pause else HugeIcons.Play,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            IconButton(
                onClick = {
                    isPlaying = false
                    visibleCount = (visibleCount + 1).coerceAtMost(totalPosts)
                },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(HugeIcons.ArrowRight01, null, modifier = Modifier.size(16.dp))
            }
            Slider(
                value = visibleCount.toFloat(),
                onValueChange = {
                    isPlaying = false
                    visibleCount = it.toInt()
                },
                valueRange = 0f..(totalPosts.coerceAtLeast(1).toFloat()),
                modifier = Modifier.weight(1f),
            )
        }

        // Info & filter row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.swarm_graph_stats, visiblePosts.size, durationSec),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            FilterChip(
                selected = hideInactive,
                onClick = { hideInactive = !hideInactive },
                label = { Text(stringResource(R.string.swarm_graph_hide_inactive), style = MaterialTheme.typography.labelSmall) },
            )
            FilterChip(
                selected = expandAll,
                onClick = { expandAll = !expandAll },
                label = { Text(stringResource(R.string.swarm_graph_expand_all), style = MaterialTheme.typography.labelSmall) },
            )
            FilterChip(
                selected = speedMultiplier > 1f,
                onClick = { speedMultiplier = if (speedMultiplier == 1f) 2f else 1f },
                label = { Text("${speedMultiplier.toInt()}x", style = MaterialTheme.typography.labelSmall) },
            )
        }

        // Topology Canvas with dashed pill nodes, weighted Bezier edges, and flying pixel-art Honeybee!
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(230.dp),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth().height(230.dp)) {
                val nodes = displayedMembers
                val boxWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val boxHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                val edgeWeights = remember(visiblePosts, expandAll) {
                    val counts = mutableMapOf<Pair<String, String>, Int>()
                    visiblePosts.forEach { post ->
                        if (post.isAllMention && !expandAll) return@forEach
                        post.recipients.forEach { r ->
                            val key = post.sender to r
                            counts[key] = (counts[key] ?: 0) + 1
                        }
                    }
                    counts
                }
                val latestEdge = visiblePosts.lastOrNull()?.let { last ->
                    last.recipients.firstOrNull()?.let { r -> last.sender to r }
                }

                Canvas(modifier = Modifier.fillMaxWidth().height(230.dp)) {
                    if (nodes.isEmpty()) return@Canvas
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val rx = (size.width * 0.34f).coerceAtLeast(60f)
                    val ry = (size.height * 0.32f).coerceAtLeast(44f)

                    // Place coordinator at top-center, others around the lower arc
                    val positions = mutableMapOf<String, Offset>()
                    val others = nodes.filter { it.name != "coordinator" }
                    positions["coordinator"] = Offset(cx, cy - ry)
                    others.forEachIndexed { i, member ->
                        val angle = if (others.size == 1) {
                            PI / 2.0
                        } else {
                            // Spread along bottom semicircle from 165 deg to 15 deg
                            val frac = i.toFloat() / (others.size - 1).coerceAtLeast(1)
                            (PI * (0.92 - 0.84 * frac))
                        }
                        positions[member.name] = Offset(
                            x = cx + (rx * cos(angle)).toFloat(),
                            y = cy + (ry * sin(angle)).toFloat(),
                        )
                    }

                    // Draw curved directed edges
                    edgeWeights.forEach { (pair, count) ->
                        val from = positions[pair.first] ?: return@forEach
                        val to = positions[pair.second] ?: return@forEach
                        val mid = Offset((from.x + to.x) / 2f, (from.y + to.y) / 2f)
                        val dx = to.x - from.x
                        val dy = to.y - from.y
                        val ctrl = Offset(mid.x - dy * 0.14f, mid.y + dx * 0.14f)
                        val isLatest = pair == latestEdge
                        val strokeWidth = (1.5f + count * 0.9f).coerceAtMost(5.5f)
                        val path = Path().apply {
                            moveTo(from.x, from.y)
                            quadraticBezierTo(ctrl.x, ctrl.y, to.x, to.y)
                        }
                        drawPath(
                            path = path,
                            color = if (isLatest) activeEdgeColor else edgeColor,
                            style = Stroke(width = strokeWidth),
                        )

                        // Animated flying pixel-art Honeybee along the latest active edge!
                        if (isLatest && (state.isLive || isPlaying)) {
                            val t = beeProgress
                            val inv = 1f - t
                            val bx = inv * inv * from.x + 2f * inv * t * ctrl.x + t * t * to.x
                            val by = inv * inv * from.y + 2f * inv * t * ctrl.y + t * t * to.y
                            drawFlyingPixelBee(center = Offset(bx, by), pixelSize = 2.6f)
                        }
                    }

                    // Node pills are rendered as interactive labeled overlays below
                }

                // Render labeled, tappable node pills at exact Canvas coordinates
                val cx = boxWidthPx / 2f
                val cy = boxHeightPx / 2f
                val rx = (boxWidthPx * 0.34f).coerceAtLeast(60f)
                val ry = (boxHeightPx * 0.32f).coerceAtLeast(44f)
                val others = nodes.filter { it.name != "coordinator" }
                val nodePositions = buildMap<String, Offset> {
                    put("coordinator", Offset(cx, cy - ry))
                    others.forEachIndexed { i, member ->
                        val angle = if (others.size == 1) {
                            PI / 2.0
                        } else {
                            val frac = i.toFloat() / (others.size - 1).coerceAtLeast(1)
                            (PI * (0.92 - 0.84 * frac))
                        }
                        put(
                            member.name,
                            Offset(
                                x = cx + (rx * cos(angle)).toFloat(),
                                y = cy + (ry * sin(angle)).toFloat(),
                            ),
                        )
                    }
                }

                Layout(
                    modifier = Modifier.fillMaxWidth().height(230.dp),
                    content = {
                        nodes.forEach { member ->
                            val isActive = member.status == SwarmMemberStatus.ACTIVE
                            val canOpen = member.name != "coordinator" && !member.conversationId.isNullOrBlank()
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(enabled = canOpen) { onSelectMember(member) },
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                border = BorderStroke(
                                    width = if (isActive) 1.5.dp else 1.dp,
                                    color = if (isActive) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant,
                                ),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(if (isActive) activeDotColor else nodeStroke),
                                    )
                                    Text(
                                        text = "@${member.name}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    },
                ) { measurables, constraints ->
                    val loose = constraints.copy(minWidth = 0, minHeight = 0)
                    val placeables = measurables.map { it.measure(loose) }
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeables.forEachIndexed { idx, placeable ->
                            val member = nodes.getOrNull(idx) ?: return@forEachIndexed
                            val pos = nodePositions[member.name] ?: return@forEachIndexed
                            val maxX = (constraints.maxWidth - placeable.width - 6).coerceAtLeast(6)
                            val maxY = (constraints.maxHeight - placeable.height - 6).coerceAtLeast(6)
                            val x = (pos.x - placeable.width / 2f).toInt().coerceIn(6, maxX)
                            val y = (pos.y - placeable.height / 2f).toInt().coerceIn(6, maxY)
                            placeable.placeRelative(x, y)
                        }
                    }
                }
            }
        }

        // Bottom legend matching Antigravity Graph
        Text(
            text = stringResource(R.string.swarm_graph_legend),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
