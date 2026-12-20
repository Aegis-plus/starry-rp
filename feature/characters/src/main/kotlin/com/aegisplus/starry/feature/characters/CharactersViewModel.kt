package com.aegisplus.starry.feature.characters

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aegisplus.starry.core.data.repository.CharacterRepository
import com.aegisplus.starry.core.model.Character
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface CharactersUiState {
    data object Loading : CharactersUiState
    data class Ready(val characters: List<Character>) : CharactersUiState
}

@HiltViewModel
class CharactersViewModel @Inject constructor(
    private val repository: CharacterRepository,
) : ViewModel() {
    val uiState: StateFlow<CharactersUiState> = repository.observeCharacters()
        .map<List<Character>, CharactersUiState> { CharactersUiState.Ready(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CharactersUiState.Loading)

    fun create(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { repository.create(name) }
    }

    fun toggleFavorite(character: Character) {
        viewModelScope.launch { repository.setFavorite(character.id, !character.favorite) }
    }

    fun delete(character: Character) {
        viewModelScope.launch { repository.delete(character.id) }
    }
}
