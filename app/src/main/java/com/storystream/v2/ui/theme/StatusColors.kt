package com.storystream.v2.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Server-status colors, which Material's color scheme has no roles for. */
@Immutable
data class StatusColors(
    val statusOnline: Color,
    val statusOffline: Color,
    val statusChecking: Color,
)

internal val DarkStatusColors = StatusColors(
    statusOnline = Color(0xFF3FCF8E),
    statusOffline = Color(0xFFE5786B),
    statusChecking = Color(0xFFE8C15A),
)

internal val LightStatusColors = StatusColors(
    statusOnline = Color(0xFF15875A),
    statusOffline = Color(0xFFC04F43),
    statusChecking = Color(0xFFB07D0A),
)

internal val LocalStatusColors = staticCompositionLocalOf { LightStatusColors }

val MaterialTheme.statusColors: StatusColors
    @Composable
    @ReadOnlyComposable
    get() = LocalStatusColors.current
