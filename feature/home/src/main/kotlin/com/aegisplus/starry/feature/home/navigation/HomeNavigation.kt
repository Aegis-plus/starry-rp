package com.aegisplus.starry.feature.home.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.aegisplus.starry.feature.home.HomeRoute
import kotlinx.serialization.Serializable

/** Chats tab: recent conversations. */
@Serializable
data object HomeDestination

/** @param onOpenChat open a chat (feature:chat, wired by the app) */
fun NavGraphBuilder.homeScreen(onBrowseCharacters: () -> Unit, onOpenChat: (chatId: String) -> Unit) {
    composable<HomeDestination> {
        HomeRoute(onBrowseCharacters = onBrowseCharacters, onOpenChat = onOpenChat)
    }
}
