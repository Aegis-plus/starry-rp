package com.aegisplus.starry.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.aegisplus.starry.core.model.AppSettings
import com.aegisplus.starry.core.model.ChatStyle
import com.aegisplus.starry.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** App preferences stored in Preferences DataStore. */
@Singleton
class AppSettingsDataSource @Inject constructor(
    @param:AppPreferences private val dataStore: DataStore<Preferences>,
) {
    val settings: Flow<AppSettings> = dataStore.data.map { p ->
        AppSettings(
            themeMode = p[THEME_MODE].toEnum(ThemeMode.System),
            amoledDark = p[AMOLED] ?: false,
            useDynamicColor = p[DYNAMIC_COLOR] ?: false,
            chatStyle = p[CHAT_STYLE].toEnum(ChatStyle.Bubble),
            chatFontScale = p[CHAT_FONT_SCALE] ?: 1f,
            onboardingDone = p[ONBOARDING_DONE] ?: false,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[THEME_MODE] = mode.name }
    }
    suspend fun setAmoledDark(enabled: Boolean) {
        dataStore.edit { it[AMOLED] = enabled }
    }
    suspend fun setDynamicColor(enabled: Boolean) {
        dataStore.edit { it[DYNAMIC_COLOR] = enabled }
    }
    suspend fun setChatStyle(style: ChatStyle) {
        dataStore.edit { it[CHAT_STYLE] = style.name }
    }
    suspend fun setChatFontScale(scale: Float) {
        dataStore.edit { it[CHAT_FONT_SCALE] = scale.coerceIn(0.8f, 1.6f) }
    }
    suspend fun setOnboardingDone(done: Boolean) {
        dataStore.edit { it[ONBOARDING_DONE] = done }
    }

    private companion object {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val AMOLED = booleanPreferencesKey("amoled_dark")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val CHAT_STYLE = stringPreferencesKey("chat_style")
        val CHAT_FONT_SCALE = floatPreferencesKey("chat_font_scale")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
    }
}

private inline fun <reified T : Enum<T>> String?.toEnum(default: T): T =
    this?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: default
