package com.aegisplus.starry.core.data.repository

import com.aegisplus.starry.core.common.newId
import com.aegisplus.starry.core.data.mapper.toEntity
import com.aegisplus.starry.core.data.mapper.toModel
import com.aegisplus.starry.core.database.dao.CharacterDao
import com.aegisplus.starry.core.model.CardExportFormat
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

    /**
     * F1 CONTRACT (owner: agent A). Imports a card file (PNG/JSON V1/V2/V3), stores its avatar
     * under filesDir and returns the saved character.
     * @throws com.aegisplus.starry.core.card.CardParseException
     */
    suspend fun importCard(bytes: ByteArray, fileName: String? = null): Character

    /** F1 CONTRACT (owner: agent A). Exports the character as a card file. */
    suspend fun exportCard(id: String, format: CardExportFormat): ByteArray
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

    override suspend fun importCard(bytes: ByteArray, fileName: String?): Character =
        TODO("agent A")

    override suspend fun exportCard(id: String, format: CardExportFormat): ByteArray =
        TODO("agent A")
}
