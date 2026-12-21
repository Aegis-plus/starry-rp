package com.aegisplus.starry.feature.connections

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aegisplus.starry.core.data.repository.ConnectionRepository
import com.aegisplus.starry.core.model.ConnectionProfile
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ConnectionsUiState(val profiles: List<ConnectionProfile>, val activeId: String?)

@HiltViewModel
class ConnectionsViewModel @Inject constructor(private val repository: ConnectionRepository) : ViewModel() {
    val state: StateFlow<ConnectionsUiState?> =
        combine(repository.profiles, repository.activeProfile) { profiles, active ->
            ConnectionsUiState(profiles, active?.id)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setActive(id: String) {
        viewModelScope.launch { repository.setActive(id) }
    }
}
