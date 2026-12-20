package com.aegisplus.starry.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.aegisplus.starry.core.database.dao.CharacterDao
import com.aegisplus.starry.core.database.dao.ChatDao
import com.aegisplus.starry.core.database.dao.PersonaDao
import com.aegisplus.starry.core.database.entity.CharacterEntity
import com.aegisplus.starry.core.database.entity.ChatEntity
import com.aegisplus.starry.core.database.entity.MessageEntity
import com.aegisplus.starry.core.database.entity.PersonaEntity
import com.aegisplus.starry.core.database.entity.SwipeEntity

@Database(
    entities = [
        CharacterEntity::class,
        PersonaEntity::class,
        ChatEntity::class,
        MessageEntity::class,
        SwipeEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class StarryDatabase : RoomDatabase() {
    abstract fun characterDao(): CharacterDao
    abstract fun personaDao(): PersonaDao
    abstract fun chatDao(): ChatDao
}
