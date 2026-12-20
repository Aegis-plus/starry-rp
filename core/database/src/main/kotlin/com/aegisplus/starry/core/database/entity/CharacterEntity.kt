package com.aegisplus.starry.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant

@Entity(tableName = "characters")
data class CharacterEntity(
    @PrimaryKey val id: String,
    val name: String,
    val nickname: String?,
    val description: String,
    val personality: String,
    val scenario: String,
    @ColumnInfo(name = "first_mes") val firstMessage: String,
    @ColumnInfo(name = "mes_example") val messageExamples: String,
    @ColumnInfo(name = "creator_notes") val creatorNotes: String,
    @ColumnInfo(name = "system_prompt") val systemPrompt: String,
    @ColumnInfo(name = "post_history_instructions") val postHistoryInstructions: String,
    @ColumnInfo(name = "alternate_greetings") val alternateGreetings: List<String>,
    @ColumnInfo(name = "group_only_greetings") val groupOnlyGreetings: List<String>,
    val tags: List<String>,
    val creator: String,
    @ColumnInfo(name = "character_version") val characterVersion: String,
    val talkativeness: Float,
    val favorite: Boolean,
    @ColumnInfo(name = "depth_prompt") val depthPrompt: String,
    @ColumnInfo(name = "depth_prompt_depth") val depthPromptDepth: Int,
    @ColumnInfo(name = "depth_prompt_role") val depthPromptRole: Int,
    @ColumnInfo(name = "linked_world_id") val linkedWorldId: String?,
    @ColumnInfo(name = "avatar_path") val avatarPath: String?,
    val spec: String,
    @ColumnInfo(name = "raw_json") val rawJson: String?,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @ColumnInfo(name = "last_chat_at") val lastChatAt: Instant?,
)
