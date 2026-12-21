package com.aegisplus.starry.feature.characters.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.aegisplus.starry.feature.characters.CharactersRoute
import com.aegisplus.starry.feature.characters.detail.CharacterDetailRoute
import kotlinx.serialization.Serializable

/** Characters tab. */
@Serializable
data object CharactersDestination

/** Character detail / editor. */
@Serializable
data class CharacterDetailDestination(val characterId: String)

fun NavController.navigateToCharacterDetail(characterId: String, navOptions: NavOptions? = null) =
    navigate(CharacterDetailDestination(characterId), navOptions)

/**
 * Characters tab (list, import) and the character detail/editor screen.
 * @param onStartChat open a chat with the character (wired by the app to the chat screen)
 * @param onOpenCharacter open [CharacterDetailDestination], usually [navigateToCharacterDetail]
 * @param onBack leave the detail screen
 */
fun NavGraphBuilder.charactersScreen(
    onStartChat: (characterId: String) -> Unit,
    onOpenCharacter: (characterId: String) -> Unit,
    onBack: () -> Unit,
) {
    composable<CharactersDestination> {
        CharactersRoute(onOpenCharacter = onOpenCharacter, onStartChat = onStartChat)
    }
    composable<CharacterDetailDestination> {
        CharacterDetailRoute(onBack = onBack, onStartChat = onStartChat)
    }
}
