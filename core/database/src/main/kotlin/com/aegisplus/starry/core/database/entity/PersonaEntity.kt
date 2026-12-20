package com.aegisplus.starry.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "personas")
data class PersonaEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val position: Int,
    val depth: Int,
    val role: Int,
    @ColumnInfo(name = "avatar_path") val avatarPath: String?,
    @ColumnInfo(name = "world_id") val worldId: String?,
    @ColumnInfo(name = "is_default") val isDefault: Boolean,
)
