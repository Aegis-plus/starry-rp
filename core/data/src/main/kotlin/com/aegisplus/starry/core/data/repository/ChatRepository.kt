package com.aegisplus.starry.core.data.repository

import com.aegisplus.starry.core.common.newId
import com.aegisplus.starry.core.data.mapper.dbValue
import com.aegisplus.starry.core.data.mapper.toEntity
import com.aegisplus.starry.core.data.mapper.toModel
import com.aegisplus.starry.core.database.dao.CharacterDao
import com.aegisplus.starry.core.database.dao.ChatDao
import com.aegisplus.starry.core.database.entity.ChatEntity
import com.aegisplus.starry.core.database.entity.MessageEntity
import com.aegisplus.starry.core.model.Chat
import com.aegisplus.starry.core.model.ChatPreview
import com.aegisplus.starry.core.model.MessageRole
import com.aegisplus.starry.core.model.Swipe
import com.aegisplus.starry.core.stformat.ChatJsonl
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Chats (one SillyTavern `.jsonl` each). Messages and swipes live in [MessageRepository].
 */
interface ChatRepository {
    /** Most recently updated chats, for the Chats tab. */
    fun observeRecentChats(limit: Int = 50): Flow<List<ChatPreview>>

    /** All chats of a character, most recent first (chat list sheet). */
    fun observeChatsForCharacter(characterId: String): Flow<List<ChatPreview>>

    fun observeChat(id: String): Flow<Chat?>

    suspend fun getChat(id: String): Chat?

    /** Id of the most recently updated chat of a character, or null if it has none. */
    suspend fun latestChatId(characterId: String): String?

    /**
     * Starts a new chat with a character, like SillyTavern's "Start new chat": the title is
     * `"<name> - <humanized date>"` and the first message holds the greeting, with the alternate
     * greetings as extra swipes. `{{char}}`/`{{user}}` are stored raw (substituted at display).
     * No greeting message is added when the character has no greeting at all.
     */
    suspend fun createChat(characterId: String): Chat

    /** Returns the latest chat of the character, creating one when it has none. */
    suspend fun openOrCreateLatestChat(characterId: String): Chat =
        latestChatId(characterId)?.let { getChat(it) } ?: createChat(characterId)

    suspend fun renameChat(id: String, title: String)

    suspend fun deleteChat(id: String)

    /**
     * The chat as a SillyTavern `.jsonl` document (via core:stformat [ChatJsonl.export]).
     * [userName] defaults to the default persona's name.
     */
    suspend fun exportChatJsonl(id: String, userName: String? = null): String
}

@Singleton
internal class RoomChatRepository @Inject constructor(
    private val dao: ChatDao,
    private val characterDao: CharacterDao,
    private val personas: PersonaRepository,
    private val clock: Clock,
) : ChatRepository {
    override fun observeRecentChats(limit: Int) =
        dao.observeRecent(limit).map { rows -> rows.map { it.toModel() } }

    override fun observeChatsForCharacter(characterId: String) =
        dao.observePreviewsForCharacter(characterId).map { rows -> rows.map { it.toModel() } }

    override fun observeChat(id: String) = dao.observeChat(id).map { it?.toModel() }

    override suspend fun getChat(id: String) = dao.getChat(id)?.toModel()

    override suspend fun latestChatId(characterId: String) = dao.latestChatId(characterId)

    override suspend fun createChat(characterId: String): Chat {
        val character = requireNotNull(characterDao.get(characterId)) { "Unknown character $characterId" }
        val now = clock.instant()
        val entity = ChatEntity(
            id = newId(),
            title = chatTitle(character.name, now, clock.zone),
            characterId = characterId,
            groupId = null,
            personaId = null,
            worldId = null,
            parentChatId = null,
            branchFromMessageId = null,
            metadataJson = "{}",
            createdAt = now,
            updatedAt = now,
            messageCount = 0,
        )
        dao.upsertChat(entity)
        val greetings = greetingSwipes(character.firstMessage, character.alternateGreetings)
        if (greetings.isNotEmpty()) {
            val message = MessageEntity(
                chatId = entity.id,
                position = 0,
                senderName = character.name,
                role = MessageRole.Character.dbValue,
                characterId = characterId,
                forceAvatar = null,
                activeSwipe = 0,
                hidden = false,
                bookmark = null,
                sendDate = now,
                extraJson = "{}",
            )
            dao.appendMessage(message, greetings.mapIndexed { i, text -> Swipe(text = text).toEntity(0, i) })
        }
        dao.touchChat(entity.id, now)
        return requireNotNull(dao.getChat(entity.id)).toModel()
    }

    override suspend fun renameChat(id: String, title: String) = dao.renameChat(id, title.trim())

    override suspend fun deleteChat(id: String) = dao.deleteChat(id)

    override suspend fun exportChatJsonl(id: String, userName: String?): String {
        val chat = requireNotNull(dao.getChat(id)) { "Unknown chat $id" }.toModel()
        val characterName = chat.characterId?.let { characterDao.get(it)?.name }.orEmpty()
        val messages = dao.getMessagesWithSwipes(id).map { it.toModel() }
        val user = userName ?: personas.defaultPersona.first().name
        return ChatJsonl.export(chat, user, characterName, messages)
    }

    companion object {
        private val humanized = DateTimeFormatter.ofPattern("yyyy-MM-dd'@'HH'h'mm'm'ss's'SSS'ms'")

        /** SillyTavern `${name} - ${humanizedDateTime()}`. */
        fun chatTitle(characterName: String, now: Instant, zone: ZoneId): String =
            "$characterName - ${humanized.format(now.atZone(zone))}"

        /**
         * SillyTavern `getFirstMessage()`: first message plus alternate greetings as swipes;
         * an empty first message is dropped when alternates exist.
         */
        fun greetingSwipes(firstMessage: String, alternateGreetings: List<String>): List<String> {
            val swipes = when {
                alternateGreetings.isEmpty() -> listOf(firstMessage)
                firstMessage.isEmpty() -> alternateGreetings
                else -> listOf(firstMessage) + alternateGreetings
            }
            // ST only adds the greeting when its visible text is not empty.
            return if (swipes.first().isEmpty()) emptyList() else swipes
        }
    }
}
