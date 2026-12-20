package com.aegisplus.starry.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.aegisplus.starry.core.database.entity.PersonaEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PersonaDao {
    @Query("SELECT * FROM personas ORDER BY is_default DESC, name COLLATE NOCASE")
    fun observeAll(): Flow<List<PersonaEntity>>

    @Upsert
    suspend fun upsert(persona: PersonaEntity)

    @Query("DELETE FROM personas WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE personas SET is_default = (id = :id)")
    suspend fun setDefault(id: String)
}
