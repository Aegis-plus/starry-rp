package com.aegisplus.starry.feature.chat

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aegisplus.starry.core.data.repository.CharacterRepository
import com.aegisplus.starry.core.data.repository.ChatRepository
import com.aegisplus.starry.core.data.repository.ConnectionRepository
import com.aegisplus.starry.core.data.repository.MessageRepository
import com.aegisplus.starry.core.data.repository.PersonaRepository
import com.aegisplus.starry.core.data.repository.SettingsRepository
import com.aegisplus.starry.core.generation.GenerationManager
import com.aegisplus.starry.core.generation.GenerationPhase
import com.aegisplus.starry.core.generation.GenerationState
import com.aegisplus.starry.core.model.AppSettings
import com.aegisplus.starry.core.model.Character
import com.aegisplus.starry.core.model.Chat
import com.aegisplus.starry.core.model.ChatMessage
import com.aegisplus.starry.core.model.ChatPreview
import com.aegisplus.starry.core.model.GenerationType
import com.aegisplus.starry.core.model.MessageRole
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Header-level state of the chat screen (messages and generation are separate flows). */
data class ChatUiState(
    val loading: Boolean = true,
    /** The chat or its character could not be found. */
    val notFound: Boolean = false,
    val chat: Chat? = null,
    val character: Character? = null,
    val userName: String = "User",
    val hasConnection: Boolean = true,
    val settings: AppSettings = AppSettings(),
)

/** One-off messages for the snackbar. */
enum class ChatSnack { Copied, ExportDone, ExportFailed }

/**
 * Chat screen. Opened with `chatId` (ChatDestination) or `characterId` (CharacterChatDestination:
 * the character's latest chat, created when it has none, or always a new one with `newChat`).
 * The current chat can change inside the screen (chat list sheet), so it is kept in [chatId].
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ChatViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val chatRepository: ChatRepository,
    private val messageRepository: MessageRepository,
    characterRepository: CharacterRepository,
    personaRepository: PersonaRepository,
    connectionRepository: ConnectionRepository,
    settingsRepository: SettingsRepository,
    private val generationManager: GenerationManager,
) : ViewModel() {
    private val chatId = MutableStateFlow(savedStateHandle.get<String>(KEY_CHAT_ID))
    private val resolveFailed = MutableStateFlow(false)
    private val snacks = Channel<ChatSnack>(Channel.BUFFERED)

    /** Composer text; also receives Impersonate output. */
    val composer = TextFieldState()

    val snackbar: Flow<ChatSnack> = snacks.receiveAsFlow()

    val currentChatId: StateFlow<String?> = chatId

    private val chat: Flow<Chat?> = chatId.flatMapLatest { id ->
        if (id == null) flowOf(null) else chatRepository.observeChat(id)
    }

    private val character: Flow<Character?> = chat
        .map { it?.characterId }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(null) else characterRepository.observeCharacter(id) }

    val uiState: StateFlow<ChatUiState> = combine(
        combine(chatId, chat, character, resolveFailed) { id, chat, character, failed -> Header(id, chat, character, failed) },
        personaRepository.defaultPersona,
        connectionRepository.activeProfile,
        settingsRepository.settings,
    ) { header, persona, profile, settings ->
        // combine only emits once every source did, so a null chat here really means missing.
        ChatUiState(
            loading = header.id == null && !header.failed,
            notFound = header.failed || (header.id != null && header.chat == null),
            chat = header.chat,
            character = header.character,
            userName = persona.name,
            hasConnection = profile != null,
            settings = settings,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatUiState())

    /** Messages of the current chat, oldest first; null while loading. */
    val messages: StateFlow<List<ChatMessage>?> = chatId
        .flatMapLatest { id -> if (id == null) flowOf(null) else messageRepository.observeMessages(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Live generation of the current chat. */
    val generation: StateFlow<GenerationState?> = chatId
        .flatMapLatest { id -> if (id == null) flowOf(null) else generationManager.observe(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Chats of the current character, for the chat list sheet. */
    val chats: StateFlow<List<ChatPreview>> = chat
        .map { it?.characterId }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else chatRepository.observeChatsForCharacter(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        if (chatId.value == null) resolveCharacterChat()
        // Impersonate streams into the composer; the final text stays there.
        viewModelScope.launch {
            generation.filterNotNull().collect { state ->
                if (state.type != GenerationType.Impersonate) return@collect
                if (state.text.isNotEmpty() || state.phase == GenerationPhase.Done) {
                    composer.setTextAndPlaceCursorAtEnd(state.text)
                }
                if (state.phase == GenerationPhase.Done) generationManager.dismiss(state.chatId)
            }
        }
    }

    private fun resolveCharacterChat() {
        val characterId = savedStateHandle.get<String>(KEY_CHARACTER_ID)
        if (characterId == null) {
            resolveFailed.value = true
            return
        }
        val newChat = savedStateHandle.get<Boolean>(KEY_NEW_CHAT) == true
        viewModelScope.launch {
            runCatching {
                if (newChat) chatRepository.createChat(characterId) else chatRepository.openOrCreateLatestChat(characterId)
            }.onSuccess { selectChat(it.id) }
                .onFailure { resolveFailed.value = true }
        }
    }

    fun selectChat(id: String) {
        savedStateHandle[KEY_CHAT_ID] = id
        chatId.value = id
    }

    // --- Generation -----------------------------------------------------------------------

    /** Sends the composer text (may be empty: then the character just replies). */
    fun send() {
        val id = chatId.value ?: return
        if (generationManager.isRunning(id)) return
        val text = composer.text.toString()
        if (generationManager.start(id, GenerationType.Normal, text)) composer.clearText()
    }

    fun stop() {
        chatId.value?.let(generationManager::stop)
    }

    fun regenerate() = start(GenerationType.Regenerate)

    fun continueReply() = start(GenerationType.Continue)

    fun impersonate() = start(GenerationType.Impersonate)

    private fun start(type: GenerationType) {
        val id = chatId.value ?: return
        generationManager.start(id, type)
    }

    fun dismissError() {
        chatId.value?.let(generationManager::dismiss)
    }

    /** Previous swipe of the last character message. */
    fun swipePrevious(message: ChatMessage) {
        if (message.activeSwipe <= 0 || isBusy()) return
        viewModelScope.launch { messageRepository.setActiveSwipe(message.id, message.activeSwipe - 1) }
    }

    /**
     * Next swipe; past the last one a new swipe is generated, except on a pristine greeting
     * (chat with only the first message), which loops like ST's overswipe behavior.
     */
    fun swipeNext(message: ChatMessage) {
        if (isBusy()) return
        val all = messages.value ?: return
        if (all.lastOrNull()?.id != message.id || message.role != MessageRole.Character) return
        when {
            message.activeSwipe < message.swipes.lastIndex -> viewModelScope.launch {
                messageRepository.setActiveSwipe(message.id, message.activeSwipe + 1)
            }
            all.size == 1 -> if (message.swipes.size > 1) {
                viewModelScope.launch { messageRepository.setActiveSwipe(message.id, 0) }
            }
            else -> start(GenerationType.Swipe)
        }
    }

    private fun isBusy() = chatId.value?.let(generationManager::isRunning) == true

    // --- Message actions --------------------------------------------------------------------

    fun editMessage(messageId: Long, text: String) {
        viewModelScope.launch { messageRepository.editMessageText(messageId, text) }
    }

    fun deleteMessage(messageId: Long) {
        viewModelScope.launch { messageRepository.deleteMessage(messageId) }
    }

    fun deleteMessagesFrom(messageId: Long) {
        viewModelScope.launch { messageRepository.deleteMessagesFrom(messageId) }
    }

    fun deleteSwipe(message: ChatMessage) {
        viewModelScope.launch { messageRepository.deleteSwipe(message.id, message.activeSwipe) }
    }

    fun setHidden(messageId: Long, hidden: Boolean) {
        viewModelScope.launch { messageRepository.setHidden(messageId, hidden) }
    }

    fun onCopied() {
        snacks.trySend(ChatSnack.Copied)
    }

    // --- Chats ------------------------------------------------------------------------------

    fun newChat() {
        val characterId = uiState.value.chat?.characterId ?: return
        viewModelScope.launch { selectChat(chatRepository.createChat(characterId).id) }
    }

    fun renameChat(id: String, title: String) {
        if (title.isBlank()) return
        viewModelScope.launch { chatRepository.renameChat(id, title) }
    }

    /** Deletes a chat; deleting the open one switches to the latest other chat (or a new one). */
    fun deleteChat(id: String) {
        val characterId = uiState.value.chat?.characterId
        viewModelScope.launch {
            generationManager.stop(id)
            if (id == chatId.value && characterId != null) {
                // Switch first so the screen never shows the deleted chat as "not found".
                val next = chats.value.firstOrNull { it.chat.id != id }?.chat?.id
                    ?: chatRepository.createChat(characterId).id
                selectChat(next)
            }
            chatRepository.deleteChat(id)
        }
    }

    /** Suggested file name for Export (SillyTavern names chat files after their title). */
    fun exportFileName(): String = "${uiState.value.chat?.title ?: "chat"}.jsonl"

    /** Builds the `.jsonl` text, or null (and a snackbar) when it fails. */
    suspend fun buildExport(): String? {
        val id = chatId.value ?: return null
        return try {
            chatRepository.exportChatJsonl(id, uiState.first { !it.loading }.userName)
        } catch (e: CancellationException) {
            throw e
        } catch (@Suppress("TooGenericExceptionCaught") e: Throwable) {
            // ChatJsonl may still be a TODO() stub (NotImplementedError is an Error).
            snacks.trySend(ChatSnack.ExportFailed)
            null
        }
    }

    fun onExportResult(success: Boolean) {
        snacks.trySend(if (success) ChatSnack.ExportDone else ChatSnack.ExportFailed)
    }

    private data class Header(val id: String?, val chat: Chat?, val character: Character?, val failed: Boolean)

    companion object {
        internal const val KEY_CHAT_ID = "chatId"
        internal const val KEY_CHARACTER_ID = "characterId"
        internal const val KEY_NEW_CHAT = "newChat"
    }
}
