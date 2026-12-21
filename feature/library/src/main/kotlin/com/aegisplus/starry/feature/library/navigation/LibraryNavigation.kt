package com.aegisplus.starry.feature.library.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.aegisplus.starry.feature.library.LibraryScreen
import com.aegisplus.starry.feature.library.personas.PersonasRoute
import kotlinx.serialization.Serializable

/** Library tab: World Info, personas, presets, regex, Quick Replies. */
@Serializable
data object LibraryDestination

/** Persona list and editor. */
@Serializable
data object PersonasDestination

fun NavController.navigateToPersonas() = navigate(PersonasDestination)

/**
 * @param onOpenConnections presets live in connection profiles for now (feature:connections, wired by the app)
 */
fun NavGraphBuilder.libraryScreen(onOpenPersonas: () -> Unit, onOpenConnections: () -> Unit, onBack: () -> Unit) {
    composable<LibraryDestination> { LibraryScreen(onOpenPersonas = onOpenPersonas, onOpenConnections = onOpenConnections) }
    composable<PersonasDestination> { PersonasRoute(onBack = onBack) }
}
