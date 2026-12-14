package com.storystream.v2.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.storystream.v2.ui.screens.BookDetailScreen
import com.storystream.v2.ui.screens.LibraryScreen
import com.storystream.v2.ui.screens.LiveScreen
import com.storystream.v2.ui.screens.PlayerScreen
import com.storystream.v2.ui.screens.SettingsScreen

private const val SETTINGS_ROUTE = "settings"
internal const val PLAYER_ROUTE = "player"
private const val BOOK_ID_ARG = "bookId"
private const val BOOK_ROUTE = "book/{$BOOK_ID_ARG}"

@Composable
fun StoryStreamNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = TopLevelDestination.LIBRARY.route,
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
        popEnterTransition = { EnterTransition.None },
        popExitTransition = { ExitTransition.None },
        modifier = modifier,
    ) {
        composable(TopLevelDestination.LIBRARY.route) { entry ->
            LibraryScreen(
                onOpenBook = { bookId ->
                    // An import can finish after the user has moved on; do not pull them back then.
                    if (entry.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        navController.navigateToBook(bookId)
                    }
                },
            )
        }
        composable(BOOK_ROUTE) { entry ->
            val bookId = entry.arguments?.getString(BOOK_ID_ARG) ?: return@composable
            BookDetailScreen(
                bookId = bookId,
                onBack = { navController.popBackStack(BOOK_ROUTE, inclusive = true) },
                onOpenPlayer = navController::navigateToPlayer,
            )
        }
        composable(TopLevelDestination.LIVE.route) {
            LiveScreen(
                onOpenSettings = navController::navigateToSettings,
                onOpenPlayer = navController::navigateToPlayer,
                onOpenBook = navController::navigateToBook,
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

fun NavHostController.navigateToBook(bookId: String) {
    navigate("book/$bookId") { launchSingleTop = true }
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
