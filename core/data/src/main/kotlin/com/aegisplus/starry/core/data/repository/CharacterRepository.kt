package com.aegisplus.starry.core.data.repository

import com.aegisplus.starry.core.card.CardParseException
import com.aegisplus.starry.core.card.CharacterCards
import com.aegisplus.starry.core.common.newId
import com.aegisplus.starry.core.data.files.AvatarStore
import com.aegisplus.starry.core.data.mapper.toEntity
import com.aegisplus.starry.core.data.mapper.toModel
import com.aegisplus.starry.core.database.dao.CharacterDao
import com.aegisplus.starry.core.model.CardExportFormat
import com.aegisplus.starry.core.model.CardSpec
import com.aegisplus.starry.core.model.Character
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

interface CharacterRepository {
    fun observeCharacters(): Flow<List<Character>>
    fun observeCharacter(id: String): Flow<Character?>
    /** Creates an empty character with just a name and returns it. */
    suspend fun create(name: String): Character
    suspend fun save(character: Character)
    suspend fun setFavorite(id: String, favorite: Boolean)
    /** Deletes the character (its chats cascade in the database) and its avatar file. */
    suspend fun delete(id: String)

    /**
     * F1 CONTRACT (owner: agent A). Imports a card file (PNG/JSON V1/V2/V3), stores its avatar
     * under filesDir and returns the saved character.
     * @throws com.aegisplus.starry.core.card.CardParseException
     */
    suspend fun importCard(bytes: ByteArray, fileName: String? = null): Character

    /** F1 CONTRACT (owner: agent A). Exports the character as a card file. */
    suspend fun exportCard(id: String, format: CardExportFormat): ByteArray

    /** The character, or null. */
    suspend fun get(id: String): Character? = observeCharacter(id).first()

    /**
     * Replaces the character's avatar with [image] (any format Android decodes; stored as PNG).
     * @throws IllegalArgumentException when [image] is not a decodable image
     */
    suspend fun setAvatar(id: String, image: ByteArray): Unit = throw UnsupportedOperationException()
}

@Singleton
internal class RoomCharacterRepository @Inject constructor(
    private val dao: CharacterDao,
    private val avatars: AvatarStore,
    private val clock: Clock,
) : CharacterRepository {
    override fun observeCharacters() = dao.observeAll().map { list -> list.map { it.toModel() } }

    override fun observeCharacter(id: String) = dao.observe(id).map { it?.toModel() }

    override suspend fun get(id: String): Character? = dao.get(id)?.toModel()

    override suspend fun create(name: String): Character {
        val now = clock.instant()
        val character = Character(id = newId(), name = name.trim(), createdAt = now, updatedAt = now)
        dao.upsert(character.toEntity())
        return character
    }

    override suspend fun save(character: Character) =
        dao.upsert(character.copy(updatedAt = clock.instant()).toEntity())

    override suspend fun setFavorite(id: String, favorite: Boolean) = dao.setFavorite(id, favorite)

    override suspend fun delete(id: String) {
        val avatarPath = dao.get(id)?.avatarPath
        dao.delete(id)
        avatars.delete(avatarPath)
        avatars.delete(avatars.file(AvatarStore.Kind.Character, id).absolutePath)
    }

    override suspend fun importCard(bytes: ByteArray, fileName: String?): Character {
        val id = newId()
        val now = clock.instant()
        val parsed = withContext(Dispatchers.Default) { CharacterCards.parse(bytes, id, now, fileName) }
        // PNG cards: keep the original file so an unchanged card exports byte-identical
        val png = parsed.avatarPng ?: parsed.avatarImage?.let { avatars.toAvatarPng(it) }
        val avatarPath = png?.let { avatars.write(AvatarStore.Kind.Character, id, it) }
        // Like SillyTavern's import (unsetPrivateFields): imported characters are not favorites
        val character = parsed.character.copy(avatarPath = avatarPath, favorite = false)
        try {
            dao.upsert(character.toEntity())
        } catch (e: Exception) {
            avatars.delete(avatarPath)
            throw e
        }
        return character
    }

    override suspend fun exportCard(id: String, format: CardExportFormat): ByteArray {
        val character = dao.get(id)?.toModel() ?: throw NoSuchElementException("No character $id")
        return withContext(Dispatchers.Default) {
            when (format) {
                CardExportFormat.Json -> CharacterCards.toJson(character).toByteArray(Charsets.UTF_8)
                CardExportFormat.Png -> {
                    val stored = avatars.read(character.avatarPath)
                    if (stored != null && isUnchangedCard(stored, character)) {
                        stored
                    } else {
                        CharacterCards.toPng(character, stored)
                    }
                }
            }
        }
    }

    override suspend fun setAvatar(id: String, image: ByteArray) {
        val character = dao.get(id)?.toModel() ?: throw NoSuchElementException("No character $id")
        val png = avatars.toAvatarPng(image) ?: throw IllegalArgumentException("Not an image")
        val path = avatars.write(AvatarStore.Kind.Character, id, png)
        dao.upsert(character.copy(avatarPath = path, updatedAt = clock.instant()).toEntity())
    }

    /** True when [png] is a card whose content still equals [character] (nothing edited since import). */
    private fun isUnchangedCard(png: ByteArray, character: Character): Boolean {
        if (CharacterCards.readPngCardJson(png) == null) return false
        val stored = try {
            CharacterCards.parse(png, character.id, character.createdAt).character
        } catch (_: CardParseException) {
            return false
        }
        return stored.comparable() == character.comparable()
    }

    private fun Character.comparable() = copy(
        favorite = false,
        avatarPath = null,
        rawJson = null,
        spec = CardSpec.V2,
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
        lastChatAt = null,
    )
}
