package com.aegisplus.starry.feature.settings.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.aegisplus.starry.feature.settings.SettingsRoute
import kotlinx.serialization.Serializable

/** Settings tab. */
@Serializable
data object SettingsDestination

/** @param onOpenConnections open the connection list (feature:connections, wired by the app) */
fun NavGraphBuilder.settingsScreen(onOpenConnections: () -> Unit) {
    composable<SettingsDestination> { SettingsRoute(onOpenConnections = onOpenConnections) }
}
