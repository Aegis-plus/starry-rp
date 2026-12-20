package com.aegisplus.starry.core.data.repository

import com.aegisplus.starry.core.datastore.AppSettingsDataSource
import com.aegisplus.starry.core.model.AppSettings
import com.aegisplus.starry.core.model.ChatStyle
import com.aegisplus.starry.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setAmoledDark(enabled: Boolean)
    suspend fun setDynamicColor(enabled: Boolean)
    suspend fun setChatStyle(style: ChatStyle)
}

@Singleton
internal class DataStoreSettingsRepository @Inject constructor(
    private val source: AppSettingsDataSource,
) : SettingsRepository {
    override val settings = source.settings
    override suspend fun setThemeMode(mode: ThemeMode) { source.setThemeMode(mode) }
    override suspend fun setAmoledDark(enabled: Boolean) { source.setAmoledDark(enabled) }
    override suspend fun setDynamicColor(enabled: Boolean) { source.setDynamicColor(enabled) }
    override suspend fun setChatStyle(style: ChatStyle) { source.setChatStyle(style) }
}
