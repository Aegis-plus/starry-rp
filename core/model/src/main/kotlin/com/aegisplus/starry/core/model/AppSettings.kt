package com.aegisplus.starry.core.model

enum class ThemeMode { System, Light, Dark }

enum class ChatStyle { Bubble, Flat, Document }

/** User-facing app preferences (not generation settings). */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val amoledDark: Boolean = false,
    val useDynamicColor: Boolean = false,
    val chatStyle: ChatStyle = ChatStyle.Bubble,
    val chatFontScale: Float = 1f,
    val onboardingDone: Boolean = false,
)
