package me.rerere.rikkahub.service

import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart

/**
 * Pure helpers for ChatService.generateTitle. Extracted so a title always ends up set,
 * even when the fast model is unavailable, fails, or returns nothing usable.
 */
internal const val TITLE_FALLBACK_MAX_CHARS = 60

/** First non-blank line of the first USER message, trimmed and capped; null when none. */
internal fun titleFallbackFrom(messages: List<UIMessage>): String? {
    val firstUserMessage = messages.firstOrNull { it.role == MessageRole.USER } ?: return null
    val actionMetaText = firstUserMessage.parts
        .filterIsInstance<UIMessagePart.Text>()
        .firstNotNullOfOrNull { part ->
            val meta = part.metadata?.get("rikkahub.action")?.jsonObject ?: return@firstNotNullOfOrNull null
            val userText = meta["user_text"]?.jsonPrimitive?.contentOrNull?.trim()
            val label = meta["label"]?.jsonPrimitive?.contentOrNull?.trim()
            userText?.takeIf { it.isNotEmpty() } ?: label?.takeIf { it.isNotEmpty() }
        }
    val firstNonBlankLine = (actionMetaText ?: firstUserMessage.toText())
        .lineSequence()
        .map { it.trim() }
        .firstOrNull { it.isNotBlank() }
        ?: return null
    return firstNonBlankLine
        .replace(Regex("\\s+"), " ")
        .take(TITLE_FALLBACK_MAX_CHARS)
}

/** Background generation must not clobber a title the user or an earlier run already set. */
internal fun shouldWriteTitle(force: Boolean, storedTitle: String): Boolean = force || storedTitle.isBlank()
