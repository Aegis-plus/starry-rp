package com.aegisplus.starry

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aegisplus.starry.core.data.repository.SettingsRepository
import com.aegisplus.starry.core.model.AppSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** Loads app settings (theme) before the first frame; null while loading keeps the splash up. */
@HiltViewModel
class MainActivityViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
) : ViewModel() {
    val settings: StateFlow<AppSettings?> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
}
