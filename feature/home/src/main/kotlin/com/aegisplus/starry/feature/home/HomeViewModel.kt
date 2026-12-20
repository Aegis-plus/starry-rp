package com.aegisplus.starry.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aegisplus.starry.core.data.repository.ChatRepository
import com.aegisplus.starry.core.model.ChatPreview
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class Ready(val chats: List<ChatPreview>) : HomeUiState
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    chatRepository: ChatRepository,
) : ViewModel() {
    val uiState: StateFlow<HomeUiState> = chatRepository.observeRecentChats()
        .map<List<ChatPreview>, HomeUiState> { HomeUiState.Ready(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState.Loading)
}
