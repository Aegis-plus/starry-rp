package com.aegisplus.starry.feature.home.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.aegisplus.starry.feature.home.HomeRoute
import kotlinx.serialization.Serializable

/** Chats tab: recent conversations. */
@Serializable
data object HomeDestination

fun NavGraphBuilder.homeScreen(onBrowseCharacters: () -> Unit) {
    composable<HomeDestination> {
        HomeRoute(onBrowseCharacters = onBrowseCharacters)
    }
}
