package com.aegisplus.starry.core.stformat

import com.aegisplus.starry.core.model.Chat
import com.aegisplus.starry.core.model.ChatMessage

/** A chat read from a SillyTavern `.jsonl` file. Message ids/chatId are placeholders (0 / ""). */
class ImportedChat(
    val userName: String,
    val characterName: String,
    /** `chat_metadata` JSON object, whole. */
    val metadataJson: String,
    val messages: List<ChatMessage>,
)

/**
 * F1 CONTRACT (owner: agent A). SillyTavern chat `.jsonl`: line 1 header
 * (`user_name`, `character_name`, `create_date`, `chat_metadata`), then one message per line
 * (`name`, `is_user`, `is_system`, `send_date`, `mes`, `extra`, `swipes`, `swipe_id`, `swipe_info`, ...).
 * Lossless: unknown fields come from `extraJson`/`infoJson`/`metadataJson`.
 */
object ChatJsonl {
    fun export(chat: Chat, userName: String, characterName: String, messages: List<ChatMessage>): String =
        TODO("agent A")

    fun import(jsonl: String): ImportedChat = TODO("agent A")
}
