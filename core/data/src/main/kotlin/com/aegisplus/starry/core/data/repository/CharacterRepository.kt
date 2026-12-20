package com.aegisplus.starry.core.data.repository

import com.aegisplus.starry.core.common.newId
import com.aegisplus.starry.core.data.mapper.toEntity
import com.aegisplus.starry.core.data.mapper.toModel
import com.aegisplus.starry.core.database.dao.CharacterDao
import com.aegisplus.starry.core.model.Character
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

interface CharacterRepository {
    fun observeCharacters(): Flow<List<Character>>
    fun observeCharacter(id: String): Flow<Character?>
    /** Creates an empty character with just a name and returns it. */
    suspend fun create(name: String): Character
    suspend fun save(character: Character)
    suspend fun setFavorite(id: String, favorite: Boolean)
    suspend fun delete(id: String)
}

@Singleton
internal class RoomCharacterRepository @Inject constructor(
    private val dao: CharacterDao,
    private val clock: Clock,
) : CharacterRepository {
    override fun observeCharacters() = dao.observeAll().map { list -> list.map { it.toModel() } }

    override fun observeCharacter(id: String) = dao.observe(id).map { it?.toModel() }

    override suspend fun create(name: String): Character {
        val now = clock.instant()
        val character = Character(id = newId(), name = name.trim(), createdAt = now, updatedAt = now)
        dao.upsert(character.toEntity())
        return character
    }

    override suspend fun save(character: Character) =
        dao.upsert(character.copy(updatedAt = clock.instant()).toEntity())

    override suspend fun setFavorite(id: String, favorite: Boolean) = dao.setFavorite(id, favorite)

    override suspend fun delete(id: String) = dao.delete(id)
}
