package com.storystream.v2.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.storystream.v2.ui.screens.LibraryScreen
import com.storystream.v2.ui.screens.LiveScreen
import com.storystream.v2.ui.screens.PlayerScreen
import com.storystream.v2.ui.screens.SettingsScreen

private const val SETTINGS_ROUTE = "settings"
internal const val PLAYER_ROUTE = "player"

@Composable
fun StoryStreamNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = TopLevelDestination.LIBRARY.route,
        modifier = modifier,
    ) {
        composable(TopLevelDestination.LIBRARY.route) { LibraryScreen() }
        composable(TopLevelDestination.LIVE.route) {
            LiveScreen(
                onOpenSettings = navController::navigateToSettings,
                onOpenPlayer = navController::navigateToPlayer,
            )
        }
        composable(PLAYER_ROUTE) {
            PlayerScreen(
                onBack = { navController.popBackStack(PLAYER_ROUTE, inclusive = true) },
                onOpenSettings = navController::navigateToSettings,
            )
        }
        composable(SETTINGS_ROUTE) {
            // popBackStack on the entry's own route ignores a second tap during the exit animation.
            SettingsScreen(onBack = { navController.popBackStack(SETTINGS_ROUTE, inclusive = true) })
        }
    }
}

fun NavHostController.navigateToTab(tab: TopLevelDestination) {
    navigate(tab.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

fun NavHostController.navigateToSettings() {
    navigate(SETTINGS_ROUTE) { launchSingleTop = true }
}

fun NavHostController.navigateToPlayer() {
    navigate(PLAYER_ROUTE) {
        // A player further down the stack (under Settings) is replaced, not duplicated.
        popUpTo(PLAYER_ROUTE) { inclusive = true }
        launchSingleTop = true
    }
}
