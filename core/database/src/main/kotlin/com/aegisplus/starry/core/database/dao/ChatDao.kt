package com.aegisplus.starry.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.aegisplus.starry.core.database.entity.ChatEntity
import com.aegisplus.starry.core.database.entity.ChatPreviewRow
import com.aegisplus.starry.core.database.entity.MessageEntity
import com.aegisplus.starry.core.database.entity.MessageWithSwipes
import com.aegisplus.starry.core.database.entity.SwipeEntity
import kotlinx.coroutines.flow.Flow
import java.time.Instant

@Dao
interface ChatDao {
    @Query(
        """
        SELECT chats.*,
               characters.name AS display_name,
               characters.avatar_path AS avatar_path,
               (SELECT swipes.text FROM messages
                  JOIN swipes ON swipes.message_id = messages.id AND swipes.swipe_index = messages.active_swipe
                 WHERE messages.chat_id = chats.id
                 ORDER BY messages.position DESC LIMIT 1) AS last_message
          FROM chats
          LEFT JOIN characters ON characters.id = chats.character_id
         ORDER BY chats.updated_at DESC
         LIMIT :limit
        """,
    )
    fun observeRecent(limit: Int = 50): Flow<List<ChatPreviewRow>>

    @Query(
        """
        SELECT chats.*,
               characters.name AS display_name,
               characters.avatar_path AS avatar_path,
               (SELECT swipes.text FROM messages
                  JOIN swipes ON swipes.message_id = messages.id AND swipes.swipe_index = messages.active_swipe
                 WHERE messages.chat_id = chats.id
                 ORDER BY messages.position DESC LIMIT 1) AS last_message
          FROM chats
          LEFT JOIN characters ON characters.id = chats.character_id
         WHERE chats.character_id = :characterId
         ORDER BY chats.updated_at DESC
        """,
    )
    fun observePreviewsForCharacter(characterId: String): Flow<List<ChatPreviewRow>>

    @Query("SELECT * FROM chats WHERE character_id = :characterId ORDER BY updated_at DESC")
    fun observeForCharacter(characterId: String): Flow<List<ChatEntity>>

    @Query("SELECT id FROM chats WHERE character_id = :characterId ORDER BY updated_at DESC LIMIT 1")
    suspend fun latestChatId(characterId: String): String?

    @Query("SELECT * FROM chats WHERE id = :id")
    fun observeChat(id: String): Flow<ChatEntity?>

    @Query("SELECT * FROM chats WHERE id = :id")
    suspend fun getChat(id: String): ChatEntity?

    @Upsert
    suspend fun upsertChat(chat: ChatEntity)

    @Query("UPDATE chats SET title = :title WHERE id = :id")
    suspend fun renameChat(id: String, title: String)

    @Query("DELETE FROM chats WHERE id = :id")
    suspend fun deleteChat(id: String)

    /** Refreshes `updated_at` and `message_count` of a chat and `last_chat_at` of its character. */
    @Transaction
    suspend fun touchChat(chatId: String, now: Instant) {
        updateChatStats(chatId, now)
        touchCharacterOfChat(chatId, now)
    }

    @Query(
        """
        UPDATE chats SET updated_at = :now,
               message_count = (SELECT COUNT(*) FROM messages WHERE chat_id = :chatId)
         WHERE id = :chatId
        """,
    )
    suspend fun updateChatStats(chatId: String, now: Instant)

    @Query("UPDATE characters SET last_chat_at = :now WHERE id = (SELECT character_id FROM chats WHERE id = :chatId)")
    suspend fun touchCharacterOfChat(chatId: String, now: Instant)

    @Query("SELECT * FROM messages WHERE chat_id = :chatId ORDER BY position")
    fun observeMessages(chatId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM swipes WHERE message_id IN (SELECT id FROM messages WHERE chat_id = :chatId) ORDER BY message_id, swipe_index")
    fun observeSwipes(chatId: String): Flow<List<SwipeEntity>>

    @Transaction
    @Query("SELECT * FROM messages WHERE chat_id = :chatId ORDER BY position")
    fun observeMessagesWithSwipes(chatId: String): Flow<List<MessageWithSwipes>>

    @Transaction
    @Query("SELECT * FROM messages WHERE chat_id = :chatId ORDER BY position")
    suspend fun getMessagesWithSwipes(chatId: String): List<MessageWithSwipes>

    @Transaction
    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun getMessageWithSwipes(id: Long): MessageWithSwipes?

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun getMessage(id: Long): MessageEntity?

    @Query("SELECT COALESCE(MAX(position), -1) FROM messages WHERE chat_id = :chatId")
    suspend fun maxPosition(chatId: String): Int

    @Query("SELECT * FROM swipes WHERE message_id = :messageId ORDER BY swipe_index")
    suspend fun getSwipes(messageId: Long): List<SwipeEntity>

    @Query("SELECT * FROM swipes WHERE message_id = :messageId AND swipe_index = :index")
    suspend fun getSwipe(messageId: Long, index: Int): SwipeEntity?

    @Insert
    suspend fun insertMessage(message: MessageEntity): Long

    @Update
    suspend fun updateMessage(message: MessageEntity)

    @Query("UPDATE messages SET active_swipe = :index WHERE id = :messageId")
    suspend fun setActiveSwipe(messageId: Long, index: Int)

    @Query("UPDATE messages SET hidden = :hidden WHERE id = :messageId")
    suspend fun setHidden(messageId: Long, hidden: Boolean)

    @Query("UPDATE swipes SET text = :text WHERE message_id = :messageId AND swipe_index = :index")
    suspend fun updateSwipeText(messageId: Long, index: Int, text: String)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun deleteMessage(id: Long)

    @Query("DELETE FROM messages WHERE chat_id = :chatId AND position >= :position")
    suspend fun deleteMessagesFrom(chatId: String, position: Int)

    @Query("DELETE FROM swipes WHERE message_id = :messageId")
    suspend fun deleteSwipes(messageId: Long)

    @Upsert
    suspend fun upsertSwipes(swipes: List<SwipeEntity>)

    @Upsert
    suspend fun upsertSwipe(swipe: SwipeEntity)

    /** Inserts a message with its swipes and returns the message id. */
    @Transaction
    suspend fun insertMessageWithSwipes(message: MessageEntity, swipes: List<SwipeEntity>): Long {
        val id = insertMessage(message)
        upsertSwipes(swipes.map { it.copy(messageId = id) })
        return id
    }

    /** Appends a message after the last one of its chat and returns its id. */
    @Transaction
    suspend fun appendMessage(message: MessageEntity, swipes: List<SwipeEntity>): Long {
        val position = maxPosition(message.chatId) + 1
        return insertMessageWithSwipes(message.copy(position = position), swipes)
    }

    /** Replaces all swipes of a message (used to re-index after deleting one). */
    @Transaction
    suspend fun replaceSwipes(messageId: Long, swipes: List<SwipeEntity>, activeSwipe: Int) {
        deleteSwipes(messageId)
        upsertSwipes(swipes.mapIndexed { i, s -> s.copy(messageId = messageId, index = i) })
        setActiveSwipe(messageId, activeSwipe)
    }
}
