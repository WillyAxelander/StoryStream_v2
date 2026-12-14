package com.storystream.v2.data.settings

import com.storystream.v2.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val settingsFlow: Flow<AppSettings>

    /** Both URLs are normalized before they are saved. */
    suspend fun updateServerUrls(primaryUrl: String, fallbackUrl: String)

    suspend fun setThemeMode(mode: ThemeMode)

    suspend fun setAutoBookmark(enabled: Boolean)

    /** The playback and reading values are clamped to their ranges in [AppSettings]. */
    suspend fun setPlaybackSpeed(speed: Float)

    suspend fun setPlaybackPitch(pitch: Float)

    suspend fun setReaderFontSizeSp(sizeSp: Float)
}
