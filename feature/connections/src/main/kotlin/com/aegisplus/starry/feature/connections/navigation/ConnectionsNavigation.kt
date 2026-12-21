package com.aegisplus.starry.feature.connections.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.aegisplus.starry.feature.connections.ConnectionsRoute
import com.aegisplus.starry.feature.connections.editor.ConnectionEditorRoute
import kotlinx.serialization.Serializable

/** List of saved connection profiles. */
@Serializable
data object ConnectionsDestination

/** Connection profile editor; [profileId] null = new profile. */
@Serializable
data class ConnectionEditorDestination(val profileId: String? = null)

fun NavController.navigateToConnections(navOptions: NavOptions? = null) = navigate(ConnectionsDestination, navOptions)

fun NavController.navigateToConnectionEditor(profileId: String?, navOptions: NavOptions? = null) =
    navigate(ConnectionEditorDestination(profileId), navOptions)

/**
 * Connection list and editor.
 * @param onOpenEditor open [ConnectionEditorDestination], usually [navigateToConnectionEditor]
 * @param onBack leave the current screen
 */
fun NavGraphBuilder.connectionsScreen(onOpenEditor: (profileId: String?) -> Unit, onBack: () -> Unit) {
    composable<ConnectionsDestination> { ConnectionsRoute(onOpenEditor = onOpenEditor, onBack = onBack) }
    composable<ConnectionEditorDestination> { ConnectionEditorRoute(onBack = onBack) }
}
