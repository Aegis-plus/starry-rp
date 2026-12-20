package com.aegisplus.starry.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import com.aegisplus.starry.R
import com.aegisplus.starry.feature.characters.navigation.CharactersDestination
import com.aegisplus.starry.feature.home.navigation.HomeDestination
import com.aegisplus.starry.feature.library.navigation.LibraryDestination
import com.aegisplus.starry.feature.settings.navigation.SettingsDestination
import kotlin.reflect.KClass

/** The four tabs shown in the navigation bar / rail. */
enum class TopLevelDestination(
    val route: Any,
    val routeClass: KClass<*>,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    @param:StringRes val label: Int,
) {
    Chats(HomeDestination, HomeDestination::class, Icons.Filled.ChatBubble, Icons.AutoMirrored.Outlined.Chat, R.string.tab_chats),
    Characters(CharactersDestination, CharactersDestination::class, Icons.Filled.People, Icons.Outlined.People, R.string.tab_characters),
    Library(LibraryDestination, LibraryDestination::class, Icons.AutoMirrored.Filled.LibraryBooks, Icons.AutoMirrored.Outlined.LibraryBooks, R.string.tab_library),
    Settings(SettingsDestination, SettingsDestination::class, Icons.Filled.Settings, Icons.Outlined.Settings, R.string.tab_settings),
}
