package com.storystream.v2.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.outlined.Public
import androidx.compose.ui.graphics.vector.ImageVector
import com.storystream.v2.R

/** The two bottom-navigation tabs. */
enum class TopLevelDestination(
    val route: String,
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    LIBRARY(
        route = "library",
        labelRes = R.string.tab_library,
        selectedIcon = Icons.AutoMirrored.Filled.LibraryBooks,
        unselectedIcon = Icons.AutoMirrored.Outlined.LibraryBooks,
    ),
    LIVE(
        route = "live",
        labelRes = R.string.tab_live,
        selectedIcon = Icons.Filled.Public,
        unselectedIcon = Icons.Outlined.Public,
    ),
    ;

    companion object {
        /** Returns null for routes that are not tabs, such as Settings. */
        fun fromRoute(route: String?): TopLevelDestination? = entries.find { it.route == route }
    }
}
