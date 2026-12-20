package com.aegisplus.starry.core.data.repository

import com.aegisplus.starry.core.data.mapper.dbValue
import com.aegisplus.starry.core.data.mapper.toEntity
import com.aegisplus.starry.core.data.mapper.toModel
import com.aegisplus.starry.core.database.dao.ChatDao
import com.aegisplus.starry.core.database.entity.MessageEntity
import com.aegisplus.starry.core.model.ChatMessage
import com.aegisplus.starry.core.model.MessageRole
import com.aegisplus.starry.core.model.Swipe
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Messages and swipes of chats. Every change that alters the conversation refreshes the chat's
 * `updated_at`/`message_count` and the character's `last_chat_at`, unless `touch = false`
 * (used for frequent partial saves while streaming).
 */
interface MessageRepository {
    /** Messages of a chat, oldest first. */
    fun observeMessages(chatId: String): Flow<List<ChatMessage>>

    suspend fun getMessages(chatId: String): List<ChatMessage>

    suspend fun getMessage(id: Long): ChatMessage?

    /** Appends a message at the end of the chat and returns it (with its new id). */
    suspend fun appendMessage(
        chatId: String,
        senderName: String,
        role: MessageRole,
        swipes: List<Swipe>,
        characterId: String? = null,
        activeSwipe: Int = 0,
        sendDate: Instant? = null,
        extraJson: String = "{}",
    ): ChatMessage

    /** Appends a user message with [text] as its only swipe. */
    suspend fun appendUserMessage(chatId: String, userName: String, text: String): ChatMessage =
        appendMessage(chatId, userName, MessageRole.User, listOf(Swipe(text = text)))

    /** Writes swipe [index] of a message (inserting it when it does not exist yet). */
    suspend fun updateSwipe(messageId: Long, index: Int, swipe: Swipe, touch: Boolean = true)

    /** Adds a swipe at the end, makes it active when [activate], and returns its index. */
    suspend fun addSwipe(messageId: Long, swipe: Swipe, activate: Boolean = true): Int

    suspend fun setActiveSwipe(messageId: Long, index: Int)

    /** Deletes one swipe (the message keeps at least one) and re-indexes the rest. */
    suspend fun deleteSwipe(messageId: Long, index: Int)

    /** Replaces the text of the active swipe. */
    suspend fun editMessageText(messageId: Long, text: String)

    /** SillyTavern `is_system`: hidden messages stay visible but are left out of the prompt. */
    suspend fun setHidden(messageId: Long, hidden: Boolean)

    suspend fun deleteMessage(messageId: Long)

    /** Deletes the message and every message after it ("delete from here"). */
    suspend fun deleteMessagesFrom(messageId: Long)
}

@Singleton
internal class RoomMessageRepository @Inject constructor(
    private val dao: ChatDao,
    private val clock: Clock,
) : MessageRepository {
    override fun observeMessages(chatId: String) =
        dao.observeMessagesWithSwipes(chatId).map { rows -> rows.map { it.toModel() } }

    override suspend fun getMessages(chatId: String) = dao.getMessagesWithSwipes(chatId).map { it.toModel() }

    override suspend fun getMessage(id: Long) = dao.getMessageWithSwipes(id)?.toModel()

    override suspend fun appendMessage(
        chatId: String,
        senderName: String,
        role: MessageRole,
        swipes: List<Swipe>,
        characterId: String?,
        activeSwipe: Int,
        sendDate: Instant?,
        extraJson: String,
    ): ChatMessage {
        require(swipes.isNotEmpty()) { "A message needs at least one swipe" }
        val now = clock.instant()
        val entity = MessageEntity(
            chatId = chatId,
            position = 0,
            senderName = senderName,
            role = role.dbValue,
            characterId = characterId,
            forceAvatar = null,
            activeSwipe = activeSwipe.coerceIn(0, swipes.lastIndex),
            hidden = false,
            bookmark = null,
            sendDate = sendDate ?: now,
            extraJson = extraJson,
        )
        val id = dao.appendMessage(entity, swipes.mapIndexed { i, s -> s.toEntity(0, i) })
        dao.touchChat(chatId, now)
        return requireNotNull(dao.getMessageWithSwipes(id)).toModel()
    }

    override suspend fun updateSwipe(messageId: Long, index: Int, swipe: Swipe, touch: Boolean) {
        dao.upsertSwipe(swipe.toEntity(messageId, index))
        if (touch) touch(messageId)
    }

    override suspend fun addSwipe(messageId: Long, swipe: Swipe, activate: Boolean): Int {
        val index = dao.getSwipes(messageId).size
        dao.upsertSwipe(swipe.toEntity(messageId, index))
        if (activate) dao.setActiveSwipe(messageId, index)
        touch(messageId)
        return index
    }

    override suspend fun setActiveSwipe(messageId: Long, index: Int) {
        val count = dao.getSwipes(messageId).size
        if (count == 0) return
        dao.setActiveSwipe(messageId, index.coerceIn(0, count - 1))
        touch(messageId)
    }

    override suspend fun deleteSwipe(messageId: Long, index: Int) {
        val message = dao.getMessage(messageId) ?: return
        val swipes = dao.getSwipes(messageId)
        if (swipes.size <= 1 || index !in swipes.indices) return
        val remaining = swipes.filterIndexed { i, _ -> i != index }
        val active = when {
            message.activeSwipe > index -> message.activeSwipe - 1
            message.activeSwipe == index -> index.coerceAtMost(remaining.lastIndex)
            else -> message.activeSwipe
        }
        dao.replaceSwipes(messageId, remaining, active)
        touch(messageId)
    }

    override suspend fun editMessageText(messageId: Long, text: String) {
        val message = dao.getMessage(messageId) ?: return
        dao.updateSwipeText(messageId, message.activeSwipe, text)
        touch(messageId)
    }

    override suspend fun setHidden(messageId: Long, hidden: Boolean) {
        dao.setHidden(messageId, hidden)
        touch(messageId)
    }

    override suspend fun deleteMessage(messageId: Long) {
        val message = dao.getMessage(messageId) ?: return
        dao.deleteMessage(messageId)
        dao.touchChat(message.chatId, clock.instant())
    }

    override suspend fun deleteMessagesFrom(messageId: Long) {
        val message = dao.getMessage(messageId) ?: return
        dao.deleteMessagesFrom(message.chatId, message.position)
        dao.touchChat(message.chatId, clock.instant())
    }

    private suspend fun touch(messageId: Long) {
        val chatId = dao.getMessage(messageId)?.chatId ?: return
        dao.touchChat(chatId, clock.instant())
    }
}
