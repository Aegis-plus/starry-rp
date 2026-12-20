package com.aegisplus.starry.feature.characters.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.aegisplus.starry.feature.characters.CharactersRoute
import kotlinx.serialization.Serializable

/** Characters tab. */
@Serializable
data object CharactersDestination

fun NavGraphBuilder.charactersScreen() {
    composable<CharactersDestination> { CharactersRoute() }
}
