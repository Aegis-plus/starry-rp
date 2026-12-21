package com.aegisplus.starry.feature.characters

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aegisplus.starry.core.card.CardParseException
import com.aegisplus.starry.core.data.repository.CharacterRepository
import com.aegisplus.starry.core.model.Character
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface CharactersUiState {
    data object Loading : CharactersUiState
    data class Ready(val characters: List<Character>) : CharactersUiState
}

/** One-shot results shown as a snackbar or navigation. */
sealed interface CharactersEvent {
    data class Imported(val character: Character) : CharactersEvent
    /** [reason] is a technical message (may be null). */
    data class ImportFailed(val fileName: String?, val reason: String?) : CharactersEvent
    data class Created(val character: Character) : CharactersEvent
}

@HiltViewModel
class CharactersViewModel @Inject constructor(
    private val repository: CharacterRepository,
) : ViewModel() {
    val uiState: StateFlow<CharactersUiState> = repository.observeCharacters()
        .map<List<Character>, CharactersUiState> { CharactersUiState.Ready(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CharactersUiState.Loading)

    private val _importing = MutableStateFlow(false)
    /** True while a card is being imported. */
    val importing: StateFlow<Boolean> = _importing.asStateFlow()

    private val _events = Channel<CharactersEvent>(Channel.BUFFERED)
    val events: Flow<CharactersEvent> = _events.receiveAsFlow()

    fun create(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { _events.send(CharactersEvent.Created(repository.create(name))) }
    }

    /** Imports a card file's bytes (PNG, JSON or CharX). */
    fun import(bytes: ByteArray, fileName: String?) {
        viewModelScope.launch {
            _importing.value = true
            try {
                _events.send(CharactersEvent.Imported(repository.importCard(bytes, fileName)))
            } catch (e: CardParseException) {
                _events.send(CharactersEvent.ImportFailed(fileName, e.message))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.send(CharactersEvent.ImportFailed(fileName, e.message))
            } finally {
                _importing.value = false
            }
        }
    }

    /** Reports a file that could not even be read. */
    fun importReadFailed(fileName: String?, reason: String?) {
        viewModelScope.launch { _events.send(CharactersEvent.ImportFailed(fileName, reason)) }
    }

    fun toggleFavorite(character: Character) {
        viewModelScope.launch { repository.setFavorite(character.id, !character.favorite) }
    }

    fun delete(character: Character) {
        viewModelScope.launch { repository.delete(character.id) }
    }
}
