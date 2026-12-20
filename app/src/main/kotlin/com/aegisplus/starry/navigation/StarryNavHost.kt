package com.aegisplus.starry.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import com.aegisplus.starry.feature.characters.navigation.charactersScreen
import com.aegisplus.starry.feature.home.navigation.HomeDestination
import com.aegisplus.starry.feature.home.navigation.homeScreen
import com.aegisplus.starry.feature.library.navigation.libraryScreen
import com.aegisplus.starry.feature.settings.navigation.settingsScreen

@Composable
fun StarryNavHost(navController: NavHostController, modifier: Modifier = Modifier) {
    NavHost(
        navController = navController,
        startDestination = HomeDestination,
        modifier = modifier,
    ) {
        homeScreen(onBrowseCharacters = { navController.navigateToTopLevel(TopLevelDestination.Characters) })
        charactersScreen()
        libraryScreen()
        settingsScreen()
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
