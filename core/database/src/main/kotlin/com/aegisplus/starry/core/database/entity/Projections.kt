package com.aegisplus.starry.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Relation

/** Chat row joined with its character and last visible message, for the chat list. */
data class ChatPreviewRow(
    @Embedded val chat: ChatEntity,
    @ColumnInfo(name = "display_name") val displayName: String?,
    @ColumnInfo(name = "avatar_path") val avatarPath: String?,
    @ColumnInfo(name = "last_message") val lastMessage: String?,
)

/** A message with all of its swipes (unordered; sort by [SwipeEntity.index]). */
data class MessageWithSwipes(
    @Embedded val message: MessageEntity,
    @Relation(parentColumn = "id", entityColumn = "message_id")
    val swipes: List<SwipeEntity>,
)
