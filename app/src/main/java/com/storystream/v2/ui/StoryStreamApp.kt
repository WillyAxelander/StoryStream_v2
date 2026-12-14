package com.storystream.v2.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.storystream.v2.domain.ServerStatus
import com.storystream.v2.ui.components.MainBottomBar
import com.storystream.v2.ui.components.MainTopBar
import com.storystream.v2.ui.components.MiniPlayer
import com.storystream.v2.ui.components.MiniPlayerState
import com.storystream.v2.ui.navigation.StoryStreamNavHost
import com.storystream.v2.ui.navigation.TopLevelDestination
import com.storystream.v2.ui.navigation.navigateToSettings
import com.storystream.v2.ui.navigation.navigateToTab

@Composable
fun StoryStreamApp(
    serverStatus: ServerStatus,
    miniPlayer: MiniPlayerState,
    modifier: Modifier = Modifier,
    onServerStatusClick: () -> Unit = {},
    onMiniPlayerPlayPause: () -> Unit = {},
    onMiniPlayerExpand: () -> TopLevelDestination = { TopLevelDestination.LIVE },
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    // The route is null for the first frame, before the start destination is on the stack.
    val route = backStackEntry?.destination?.route ?: TopLevelDestination.LIBRARY.route
    val currentTab = TopLevelDestination.fromRoute(route)

    Scaffold(
        modifier = modifier,
        // Vertical insets are handled by the bars, or by screens that bring their own.
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
        topBar = {
            if (currentTab != null) {
                MainTopBar(
                    serverStatus = serverStatus,
                    onServerStatusClick = {
                        onServerStatusClick()
                        navController.navigateToSettings()
                    },
                    onSettingsClick = navController::navigateToSettings,
                )
            }
        },
        bottomBar = {
            Column {
                AnimatedVisibility(
                    visible = miniPlayer.visible,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    MiniPlayer(
                        state = miniPlayer,
                        onPlayPause = onMiniPlayerPlayPause,
                        onExpand = {
                            val tab = onMiniPlayerExpand()
                            // Leave Settings first, so that it is not saved as part of a tab's stack.
                            if (currentTab == null) navController.popBackStack()
                            navController.navigateToTab(tab)
                        },
                        // Without the tab bar below, the player has to clear the system bar itself.
                        modifier = if (currentTab == null) Modifier.navigationBarsPadding() else Modifier,
                    )
                }
                if (currentTab != null) {
                    MainBottomBar(
                        currentTab = currentTab,
                        onTabSelected = navController::navigateToTab,
                    )
                }
            }
        },
    ) { innerPadding ->
        StoryStreamNavHost(
            navController = navController,
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        )
    }
}
