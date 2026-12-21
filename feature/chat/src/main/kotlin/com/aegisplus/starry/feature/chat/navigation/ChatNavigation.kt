package com.aegisplus.starry.feature.chat.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.aegisplus.starry.feature.chat.ChatRoute
import kotlinx.serialization.Serializable

/** An existing chat. Property names are the ViewModel's SavedStateHandle keys. */
@Serializable
data class ChatDestination(val chatId: String)

/** A character's latest chat (created when it has none), or always a new one with [newChat]. */
@Serializable
data class CharacterChatDestination(val characterId: String, val newChat: Boolean = false)

fun NavController.navigateToChat(chatId: String, navOptions: NavOptions? = null) =
    navigate(ChatDestination(chatId), navOptions)

fun NavController.navigateToCharacterChat(characterId: String, newChat: Boolean = false, navOptions: NavOptions? = null) =
    navigate(CharacterChatDestination(characterId, newChat), navOptions)

/**
 * The chat screen.
 * @param onOpenConnections open the connection setup (feature:connections, wired by the app)
 * @param onOpenCharacter open the character's detail screen (feature:characters, wired by the app)
 */
fun NavGraphBuilder.chatScreen(
    onBack: () -> Unit,
    onOpenConnections: () -> Unit,
    onOpenCharacter: (characterId: String) -> Unit,
) {
    composable<ChatDestination> {
        ChatRoute(onBack = onBack, onOpenConnections = onOpenConnections, onOpenCharacter = onOpenCharacter)
    }
    composable<CharacterChatDestination> {
        ChatRoute(onBack = onBack, onOpenConnections = onOpenConnections, onOpenCharacter = onOpenCharacter)
    }
}
