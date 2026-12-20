package com.aegisplus.starry.core.generation

import com.aegisplus.starry.core.data.repository.CharacterRepository
import com.aegisplus.starry.core.data.repository.ChatRepository
import com.aegisplus.starry.core.data.repository.ConnectionRepository
import com.aegisplus.starry.core.data.repository.MessageRepository
import com.aegisplus.starry.core.data.repository.PersonaRepository
import com.aegisplus.starry.core.llm.GenerationRequest
import com.aegisplus.starry.core.llm.LlmClient
import com.aegisplus.starry.core.llm.LlmConnection
import com.aegisplus.starry.core.llm.StreamEvent
import com.aegisplus.starry.core.model.Character
import com.aegisplus.starry.core.model.Chat
import com.aegisplus.starry.core.model.ChatMessage
import com.aegisplus.starry.core.model.ConnectionProfile
import com.aegisplus.starry.core.model.MessageRole
import com.aegisplus.starry.core.model.Persona
import com.aegisplus.starry.core.model.PromptMessage
import com.aegisplus.starry.core.model.Role
import com.aegisplus.starry.core.model.Swipe
import com.aegisplus.starry.core.prompt.BuiltPrompt
import com.aegisplus.starry.core.prompt.PromptEngine
import com.aegisplus.starry.core.prompt.PromptRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.lang.reflect.Proxy
import java.time.Instant

/**
 * An implementation of [T] whose every member throws. Fakes delegate to it (`by unimplemented()`)
 * so they keep compiling when other agents add members to the interfaces.
 */
inline fun <reified T : Any> unimplemented(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { proxy, method, args ->
        when (method.name) {
            "toString" -> "unimplemented ${T::class.simpleName}"
            "hashCode" -> System.identityHashCode(proxy)
            "equals" -> proxy === args?.firstOrNull()
            else -> throw NotImplementedError("${T::class.simpleName}.${method.name}")
        }
    } as T

val T0: Instant = Instant.parse("2026-12-20T10:00:00Z")

fun character(id: String = "char-1", name: String = "Seraphina") =
    Character(id = id, name = name, description = "Guardian", createdAt = T0, updatedAt = T0)

class FakeCharacterRepository(vararg characters: Character) : CharacterRepository by unimplemented() {
    private val all = characters.associateBy { it.id }
    override fun observeCharacter(id: String): Flow<Character?> = flowOf(all[id])
}

class FakePersonaRepository(private val persona: Persona = Persona(id = "p", name = "Alex", isDefault = true)) :
    PersonaRepository by unimplemented() {
    override val defaultPersona: Flow<Persona> get() = flowOf(persona)
}

class FakeConnectionRepository(var profile: ConnectionProfile?) : ConnectionRepository by unimplemented() {
    override val activeProfile: Flow<ConnectionProfile?> get() = flowOf(profile)
    override suspend fun connectionFor(profile: ConnectionProfile) =
        LlmConnection(profile.provider, profile.baseUrl, "secret", profile.model)
}

class FakeChatRepository(vararg chats: Chat) : ChatRepository by unimplemented() {
    private val all = chats.associateBy { it.id }
    override suspend fun getChat(id: String): Chat? = all[id]
}

/** In-memory messages, mirroring RoomMessageRepository's behavior. */
class FakeMessageRepository : MessageRepository by unimplemented() {
    val messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    private var nextId = 1L
    val swipeWrites = mutableListOf<Pair<Long, Swipe>>()

    fun seed(chatId: String, role: MessageRole, vararg texts: String, active: Int = 0): ChatMessage {
        val m = ChatMessage(
            id = nextId++,
            chatId = chatId,
            position = messages.value.size,
            senderName = if (role == MessageRole.User) "Alex" else "Seraphina",
            role = role,
            swipes = texts.map { Swipe(text = it) },
            activeSwipe = active,
            sendDate = T0,
        )
        messages.update { it + m }
        return m
    }

    override fun observeMessages(chatId: String) = messages.map { list -> list.filter { it.chatId == chatId } }
    override suspend fun getMessages(chatId: String) = messages.value.filter { it.chatId == chatId }
    override suspend fun getMessage(id: Long) = messages.value.firstOrNull { it.id == id }

    override suspend fun appendMessage(
        chatId: String,
        senderName: String,
        role: MessageRole,
        swipes: List<Swipe>,
        characterId: String?,
        activeSwipe: Int,
        sendDate: Instant?,
        extraJson: String,
    ): ChatMessage {
        val m = ChatMessage(
            id = nextId++, chatId = chatId, position = messages.value.size, senderName = senderName, role = role,
            characterId = characterId, swipes = swipes, activeSwipe = activeSwipe, sendDate = sendDate ?: T0,
            extraJson = extraJson,
        )
        messages.update { it + m }
        return m
    }

    override suspend fun appendUserMessage(chatId: String, userName: String, text: String) =
        appendMessage(chatId, userName, MessageRole.User, listOf(Swipe(text = text)))

    private fun edit(id: Long, block: (ChatMessage) -> ChatMessage) =
        messages.update { list -> list.map { if (it.id == id) block(it) else it } }

    override suspend fun updateSwipe(messageId: Long, index: Int, swipe: Swipe, touch: Boolean) {
        swipeWrites += messageId to swipe
        edit(messageId) { m ->
            val swipes = m.swipes.toMutableList()
            if (index < swipes.size) swipes[index] = swipe else swipes += swipe
            m.copy(swipes = swipes)
        }
    }

    override suspend fun addSwipe(messageId: Long, swipe: Swipe, activate: Boolean): Int {
        swipeWrites += messageId to swipe
        var index = 0
        edit(messageId) { m ->
            index = m.swipes.size
            m.copy(swipes = m.swipes + swipe, activeSwipe = if (activate) index else m.activeSwipe)
        }
        return index
    }

    override suspend fun deleteSwipe(messageId: Long, index: Int) = edit(messageId) { m ->
        val swipes = m.swipes.filterIndexed { i, _ -> i != index }
        m.copy(swipes = swipes, activeSwipe = m.activeSwipe.coerceAtMost(swipes.lastIndex))
    }

    override suspend fun deleteMessage(messageId: Long) = messages.update { list -> list.filterNot { it.id == messageId } }
}

/** Streams a fixed list of events; [onCollect] runs before them (e.g. to suspend). */
class FakeLlmClient(
    var events: List<StreamEvent> = listOf(StreamEvent.Text("Hello"), StreamEvent.Done("stop")),
    var error: Throwable? = null,
) : LlmClient by unimplemented() {
    val requests = mutableListOf<GenerationRequest>()
    var beforeEach: suspend (StreamEvent) -> Unit = {}

    override fun stream(connection: LlmConnection, request: GenerationRequest): Flow<StreamEvent> = kotlinx.coroutines.flow.flow {
        requests += request
        for (event in events) {
            beforeEach(event)
            emit(event)
        }
        error?.let { throw it }
    }
}

class FakePromptEngine : PromptEngine {
    val requests = mutableListOf<PromptRequest>()

    override fun build(request: PromptRequest): BuiltPrompt {
        requests += request
        return BuiltPrompt.Chat(request.history.map { PromptMessage(Role.User, it.text) }, 0)
    }

    override fun cleanReply(raw: String, request: PromptRequest): String =
        if (request.type == com.aegisplus.starry.core.model.GenerationType.Continue) raw else raw.trim()
}
