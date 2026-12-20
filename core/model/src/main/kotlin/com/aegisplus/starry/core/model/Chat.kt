package com.aegisplus.starry.core.model

import java.time.Instant

/** A conversation with one character or a group. Maps to one SillyTavern `.jsonl` file. */
data class Chat(
    val id: String,
    val title: String,
    val characterId: String?,
    val groupId: String? = null,
    val personaId: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val messageCount: Int = 0,
    /** SillyTavern `chat_metadata`, kept whole for lossless export. */
    val metadataJson: String = "{}",
)

/** Chat list row: chat plus what the list needs to draw it. */
data class ChatPreview(
    val chat: Chat,
    val displayName: String,
    val avatarPath: String?,
    val lastMessage: String?,
)

enum class MessageRole { User, Character, System }

/** One message. Its visible text is the active [swipes] entry. */
data class ChatMessage(
    val id: Long,
    val chatId: String,
    val position: Int,
    val senderName: String,
    val role: MessageRole,
    val characterId: String? = null,
    val swipes: List<Swipe>,
    val activeSwipe: Int = 0,
    val hidden: Boolean = false,
    val sendDate: Instant,
    /** SillyTavern `extra{}`, kept whole for lossless export. */
    val extraJson: String = "{}",
) {
    val text: String get() = swipes.getOrNull(activeSwipe)?.text.orEmpty()
}

/** One alternative reply ("swipe") of a message. */
data class Swipe(
    val text: String,
    val reasoning: String? = null,
    val reasoningDurationMs: Long? = null,
    val genStarted: Instant? = null,
    val genFinished: Instant? = null,
    val api: String? = null,
    val model: String? = null,
    val tokenCount: Int? = null,
    /** SillyTavern `swipe_info[i]`, kept whole for lossless export. */
    val infoJson: String = "{}",
)
