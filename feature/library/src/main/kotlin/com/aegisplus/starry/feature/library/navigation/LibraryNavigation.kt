package com.aegisplus.starry.feature.library.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.aegisplus.starry.feature.library.LibraryScreen
import kotlinx.serialization.Serializable

/** Library tab: World Info, personas, presets, regex, Quick Replies. */
@Serializable
data object LibraryDestination

fun NavGraphBuilder.libraryScreen() {
    composable<LibraryDestination> { LibraryScreen() }
}
