package com.aegisplus.starry.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant

@Entity(
    tableName = "chats",
    foreignKeys = [
        ForeignKey(
            entity = CharacterEntity::class,
            parentColumns = ["id"],
            childColumns = ["character_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("character_id"), Index("updated_at")],
)
data class ChatEntity(
    @PrimaryKey val id: String,
    /** Same as the `.jsonl` file name in SillyTavern. */
    val title: String,
    @ColumnInfo(name = "character_id") val characterId: String?,
    @ColumnInfo(name = "group_id") val groupId: String?,
    @ColumnInfo(name = "persona_id") val personaId: String?,
    @ColumnInfo(name = "world_id") val worldId: String?,
    @ColumnInfo(name = "parent_chat_id") val parentChatId: String?,
    @ColumnInfo(name = "branch_from_message_id") val branchFromMessageId: Long?,
    /** SillyTavern `chat_metadata`, kept whole (Author's Note, variables, timed WI...). */
    @ColumnInfo(name = "metadata_json") val metadataJson: String,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @ColumnInfo(name = "message_count") val messageCount: Int,
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatEntity::class,
            parentColumns = ["id"],
            childColumns = ["chat_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["chat_id", "position"], unique = true)],
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "chat_id") val chatId: String,
    val position: Int,
    @ColumnInfo(name = "sender_name") val senderName: String,
    /** "user" | "character" | "system" */
    val role: String,
    @ColumnInfo(name = "character_id") val characterId: String?,
    @ColumnInfo(name = "force_avatar") val forceAvatar: String?,
    @ColumnInfo(name = "active_swipe") val activeSwipe: Int,
    /** SillyTavern `is_system`: hidden from the prompt. */
    val hidden: Boolean,
    val bookmark: String?,
    @ColumnInfo(name = "send_date") val sendDate: Instant,
    /** SillyTavern `extra{}`, kept whole. */
    @ColumnInfo(name = "extra_json") val extraJson: String,
)

@Entity(
    tableName = "swipes",
    primaryKeys = ["message_id", "swipe_index"],
    foreignKeys = [
        ForeignKey(
            entity = MessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["message_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class SwipeEntity(
    @ColumnInfo(name = "message_id") val messageId: Long,
    @ColumnInfo(name = "swipe_index") val index: Int,
    val text: String,
    val reasoning: String?,
    @ColumnInfo(name = "reasoning_duration_ms") val reasoningDurationMs: Long?,
    @ColumnInfo(name = "gen_started") val genStarted: Instant?,
    @ColumnInfo(name = "gen_finished") val genFinished: Instant?,
    val api: String?,
    val model: String?,
    @ColumnInfo(name = "token_count") val tokenCount: Int?,
    /** SillyTavern `swipe_info[i]`, kept whole. */
    @ColumnInfo(name = "info_json") val infoJson: String,
)
