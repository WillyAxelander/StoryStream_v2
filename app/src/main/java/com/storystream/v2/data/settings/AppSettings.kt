package com.storystream.v2.data.settings

import com.storystream.v2.ui.theme.ThemeMode

data class AppSettings(
    val primaryServerUrl: String = "",
    val fallbackServerUrl: String = "",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val autoBookmark: Boolean = true,
)
