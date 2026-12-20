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
import com.aegisplus.starry.core.database.entity.SwipeEntity
import kotlinx.coroutines.flow.Flow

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

    @Query("SELECT * FROM chats WHERE character_id = :characterId ORDER BY updated_at DESC")
    fun observeForCharacter(characterId: String): Flow<List<ChatEntity>>

    @Upsert
    suspend fun upsertChat(chat: ChatEntity)

    @Query("DELETE FROM chats WHERE id = :id")
    suspend fun deleteChat(id: String)

    @Query("SELECT * FROM messages WHERE chat_id = :chatId ORDER BY position")
    fun observeMessages(chatId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM swipes WHERE message_id IN (SELECT id FROM messages WHERE chat_id = :chatId) ORDER BY message_id, swipe_index")
    fun observeSwipes(chatId: String): Flow<List<SwipeEntity>>

    @Insert
    suspend fun insertMessage(message: MessageEntity): Long

    @Update
    suspend fun updateMessage(message: MessageEntity)

    @Upsert
    suspend fun upsertSwipes(swipes: List<SwipeEntity>)

    /** Inserts a message with its swipes and returns the message id. */
    @Transaction
    suspend fun insertMessageWithSwipes(message: MessageEntity, swipes: List<SwipeEntity>): Long {
        val id = insertMessage(message)
        upsertSwipes(swipes.map { it.copy(messageId = id) })
        return id
    }
}
