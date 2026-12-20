package com.aegisplus.starry.feature.settings.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.aegisplus.starry.feature.settings.SettingsRoute
import kotlinx.serialization.Serializable

/** Settings tab. */
@Serializable
data object SettingsDestination

fun NavGraphBuilder.settingsScreen() {
    composable<SettingsDestination> { SettingsRoute() }
}
