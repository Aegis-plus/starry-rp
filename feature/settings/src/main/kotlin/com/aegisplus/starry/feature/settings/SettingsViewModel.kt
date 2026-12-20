package com.aegisplus.starry.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aegisplus.starry.core.data.repository.SettingsRepository
import com.aegisplus.starry.core.model.AppSettings
import com.aegisplus.starry.core.model.ChatStyle
import com.aegisplus.starry.core.model.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: SettingsRepository,
) : ViewModel() {
    val settings: StateFlow<AppSettings?> = repository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setThemeMode(mode: ThemeMode) = launch { repository.setThemeMode(mode) }
    fun setAmoledDark(enabled: Boolean) = launch { repository.setAmoledDark(enabled) }
    fun setDynamicColor(enabled: Boolean) = launch { repository.setDynamicColor(enabled) }
    fun setChatStyle(style: ChatStyle) = launch { repository.setChatStyle(style) }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
