package me.rerere.rikkahub.data.actions

/**
 * One ephemeral `/btw` side question + streaming answer. Never persisted to Room DB.
 */
data class BtwOverlayState(
    val question: String,
    val answer: String = "",
    val isStreaming: Boolean = true,
    val error: String? = null,
)

/**
 * Multi-question `/btw` history stack per conversation (matching Antigravity's
 * `Side Question · 1/N` card with Left/Right history navigation).
 */
data class BtwHistoryState(
    val items: List<BtwOverlayState> = emptyList(),
    val currentIndex: Int = 0,
) {
    val current: BtwOverlayState?
        get() = items.getOrNull(currentIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)))
}
