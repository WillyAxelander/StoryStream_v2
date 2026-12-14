package com.storystream.v2.data.settings

import com.storystream.v2.ui.theme.ThemeMode

data class AppSettings(
    val primaryServerUrl: String = "",
    val fallbackServerUrl: String = "",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val autoBookmark: Boolean = true,
    /** As shown to the listener, where 1.0 is normal. */
    val playbackSpeed: Float = DEFAULT_PLAYBACK_SPEED,
    /** As shown to the listener, where 1.0 is normal. */
    val playbackPitch: Float = DEFAULT_PLAYBACK_PITCH,
    val readerFontSizeSp: Float = DEFAULT_READER_FONT_SIZE_SP,
) {
    companion object {
        const val DEFAULT_PLAYBACK_SPEED = 1.0f
        const val DEFAULT_PLAYBACK_PITCH = 1.0f
        const val DEFAULT_READER_FONT_SIZE_SP = 18f
        val PLAYBACK_SPEED_RANGE = 0.75f..2.5f
        val PLAYBACK_PITCH_RANGE = 0.8f..1.2f
        val READER_FONT_SIZE_RANGE = 14f..26f
    }
}
