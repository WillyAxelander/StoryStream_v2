package com.storystream.v2.data.settings

import com.storystream.v2.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val settingsFlow: Flow<AppSettings>

    /** Both URLs are normalized before they are saved. */
    suspend fun updateServerUrls(primaryUrl: String, fallbackUrl: String)

    suspend fun setThemeMode(mode: ThemeMode)

    suspend fun setAutoBookmark(enabled: Boolean)
}
