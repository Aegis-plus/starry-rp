package com.aegisplus.starry.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import com.aegisplus.starry.feature.characters.navigation.charactersScreen
import com.aegisplus.starry.feature.characters.navigation.navigateToCharacterDetail
import com.aegisplus.starry.feature.chat.navigation.chatScreen
import com.aegisplus.starry.feature.chat.navigation.navigateToCharacterChat
import com.aegisplus.starry.feature.chat.navigation.navigateToChat
import com.aegisplus.starry.feature.connections.navigation.connectionsScreen
import com.aegisplus.starry.feature.connections.navigation.navigateToConnectionEditor
import com.aegisplus.starry.feature.connections.navigation.navigateToConnections
import com.aegisplus.starry.feature.home.navigation.HomeDestination
import com.aegisplus.starry.feature.home.navigation.homeScreen
import com.aegisplus.starry.feature.library.navigation.libraryScreen
import com.aegisplus.starry.feature.library.navigation.navigateToPersonas
import com.aegisplus.starry.feature.settings.navigation.settingsScreen

@Composable
fun StarryNavHost(navController: NavHostController, modifier: Modifier = Modifier) {
    val back: () -> Unit = { navController.popBackStack() }
    NavHost(
        navController = navController,
        startDestination = HomeDestination,
        modifier = modifier,
    ) {
        homeScreen(
            onBrowseCharacters = { navController.navigateToTopLevel(TopLevelDestination.Characters) },
            onOpenChat = { navController.navigateToChat(it) },
        )
        charactersScreen(
            onStartChat = { navController.navigateToCharacterChat(it) },
            onOpenCharacter = { navController.navigateToCharacterDetail(it) },
            onBack = back,
        )
        libraryScreen(
            onOpenPersonas = { navController.navigateToPersonas() },
            onOpenConnections = { navController.navigateToConnections() },
            onBack = back,
        )
        settingsScreen(onOpenConnections = { navController.navigateToConnections() })
        chatScreen(
            onBack = back,
            onOpenConnections = { navController.navigateToConnections() },
            onOpenCharacter = { navController.navigateToCharacterDetail(it) },
        )
        connectionsScreen(
            onOpenEditor = { navController.navigateToConnectionEditor(it) },
            onBack = back,
        )
    }
}

/** Switches tab, keeping one copy of each tab on the back stack and restoring its state. */
fun NavHostController.navigateToTopLevel(destination: TopLevelDestination) {
    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
