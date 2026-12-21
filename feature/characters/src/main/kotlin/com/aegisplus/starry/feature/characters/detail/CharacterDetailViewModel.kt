package com.aegisplus.starry.feature.characters.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.aegisplus.starry.core.data.repository.CharacterRepository
import com.aegisplus.starry.core.model.CardExportFormat
import com.aegisplus.starry.core.model.Character
import com.aegisplus.starry.feature.characters.navigation.CharacterDetailDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CharacterDetailState(
    val loading: Boolean = true,
    /** Saved version. */
    val original: Character? = null,
    /** Edited version shown in the form. */
    val draft: Character? = null,
) {
    val dirty: Boolean get() = original != null && draft != null && original != draft
}

sealed interface CharacterDetailEvent {
    data object Deleted : CharacterDetailEvent
    data object NotFound : CharacterDetailEvent
    data class Message(val kind: Kind, val detail: String? = null) : CharacterDetailEvent {
        enum class Kind { Saved, Exported, ExportFailed, AvatarFailed }
    }
    /** Saved; proceed to chat. */
    data class StartChat(val characterId: String) : CharacterDetailEvent

    /** Saved; leave the screen. */
    data object Close : CharacterDetailEvent
}

@HiltViewModel
class CharacterDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: CharacterRepository,
) : ViewModel() {
    private val characterId = savedStateHandle.toRoute<CharacterDetailDestination>().characterId
    private val _state = MutableStateFlow(CharacterDetailState())
    val state: StateFlow<CharacterDetailState> = _state.asStateFlow()
    private val _events = Channel<CharacterDetailEvent>(Channel.BUFFERED)
    val events: Flow<CharacterDetailEvent> = _events.receiveAsFlow()

    init {
        viewModelScope.launch {
            val character = repository.get(characterId)
            if (character == null) {
                _events.send(CharacterDetailEvent.NotFound)
            } else {
                _state.value = CharacterDetailState(loading = false, original = character, draft = character)
            }
        }
    }

    fun edit(transform: (Character) -> Character) = _state.update { s -> s.copy(draft = s.draft?.let(transform)) }

    enum class AfterSave { Stay, Chat, Close }

    fun save(after: AfterSave = AfterSave.Stay) {
        val draft = _state.value.draft ?: return
        viewModelScope.launch {
            if (_state.value.dirty) {
                val saved = draft.copy(name = draft.name.trim().ifEmpty { _state.value.original!!.name })
                repository.save(saved)
                _state.update { it.copy(original = saved, draft = saved) }
                if (after == AfterSave.Stay) _events.send(CharacterDetailEvent.Message(CharacterDetailEvent.Message.Kind.Saved))
            }
            when (after) {
                AfterSave.Stay -> Unit
                AfterSave.Chat -> _events.send(CharacterDetailEvent.StartChat(characterId))
                AfterSave.Close -> _events.send(CharacterDetailEvent.Close)
            }
        }
    }

    fun discard() = _state.update { it.copy(draft = it.original) }

    fun setAvatar(image: ByteArray) {
        viewModelScope.launch {
            try {
                repository.setAvatar(characterId, image)
                val path = repository.get(characterId)?.avatarPath
                _state.update { s -> s.copy(original = s.original?.copy(avatarPath = path), draft = s.draft?.copy(avatarPath = path)) }
            } catch (e: IllegalArgumentException) {
                _events.send(CharacterDetailEvent.Message(CharacterDetailEvent.Message.Kind.AvatarFailed, e.message))
            }
        }
    }

    /** Saves pending edits, then returns the card file's bytes (null on failure, reported as an event). */
    suspend fun export(format: CardExportFormat): ByteArray? {
        val draft = _state.value.draft
        if (_state.value.dirty && draft != null) {
            repository.save(draft)
            _state.update { it.copy(original = draft) }
        }
        return runCatching { repository.exportCard(characterId, format) }
            .onFailure {
                _events.send(CharacterDetailEvent.Message(CharacterDetailEvent.Message.Kind.ExportFailed, it.message))
            }
            .getOrNull()
    }

    fun reportExport(success: Boolean, detail: String? = null) {
        viewModelScope.launch {
            _events.send(
                CharacterDetailEvent.Message(
                    if (success) CharacterDetailEvent.Message.Kind.Exported else CharacterDetailEvent.Message.Kind.ExportFailed,
                    detail,
                ),
            )
        }
    }

    fun delete() {
        viewModelScope.launch {
            repository.delete(characterId)
            _events.send(CharacterDetailEvent.Deleted)
        }
    }
}
