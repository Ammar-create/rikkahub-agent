package me.rerere.rikkahub.ui.hooks

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lightweight bridge allowing Workspace file/folder browsers to insert an `@/workspace/...`
 * mention directly into the active chat composer and navigate back cleanly.
 */
object PendingChatMentionBus {
    private val _pendingMention = MutableStateFlow<String?>(null)
    val pendingMention: StateFlow<String?> = _pendingMention.asStateFlow()

    fun emitMention(mentionText: String) {
        _pendingMention.value = mentionText
    }

    fun consume(): String? {
        val current = _pendingMention.value
        if (current != null) _pendingMention.value = null
        return current
    }
}
