package com.aegisplus.starry.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aegisplus.starry.core.data.repository.ChatRepository
import com.aegisplus.starry.core.generation.GenerationManager
import com.aegisplus.starry.core.model.ChatPreview
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

sealed interface HomeUiState {
    data object Loading : HomeUiState

    /** [writing] = ids of chats with a reply being generated. */
    data class Ready(val chats: List<ChatPreview>, val writing: Set<String> = emptySet()) : HomeUiState
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    chatRepository: ChatRepository,
    generationManager: GenerationManager,
) : ViewModel() {
    val uiState: StateFlow<HomeUiState> = combine(
        chatRepository.observeRecentChats(),
        generationManager.states,
    ) { chats, states ->
        HomeUiState.Ready(chats, states.values.filter { it.isRunning }.map { it.chatId }.toSet())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState.Loading)
}
