package com.storystream.v2.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.storystream.v2.ui.theme.ThemeMode
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class DataStoreSettingsRepository(
    private val dataStore: DataStore<Preferences>,
) : SettingsRepository {

    override val settingsFlow: Flow<AppSettings> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map(::toSettings)
        .distinctUntilChanged()

    override suspend fun updateServerUrls(primaryUrl: String, fallbackUrl: String) {
        dataStore.edit { preferences ->
            preferences[PRIMARY_URL] = UrlNormalizer.normalize(primaryUrl)
            preferences[FALLBACK_URL] = UrlNormalizer.normalize(fallbackUrl)
        }
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[THEME_MODE] = mode.name }
    }

    override suspend fun setAutoBookmark(enabled: Boolean) {
        dataStore.edit { it[AUTO_BOOKMARK] = enabled }
    }

    override suspend fun setPlaybackSpeed(speed: Float) {
        dataStore.edit { it[PLAYBACK_SPEED] = speed.coerceIn(AppSettings.PLAYBACK_SPEED_RANGE) }
    }

    override suspend fun setPlaybackPitch(pitch: Float) {
        dataStore.edit { it[PLAYBACK_PITCH] = pitch.coerceIn(AppSettings.PLAYBACK_PITCH_RANGE) }
    }

    override suspend fun setReaderFontSizeSp(sizeSp: Float) {
        dataStore.edit { it[READER_FONT_SIZE] = sizeSp.coerceIn(AppSettings.READER_FONT_SIZE_RANGE) }
    }

    private fun toSettings(preferences: Preferences): AppSettings {
        val defaults = AppSettings()
        return AppSettings(
            primaryServerUrl = preferences[PRIMARY_URL] ?: defaults.primaryServerUrl,
            fallbackServerUrl = preferences[FALLBACK_URL] ?: defaults.fallbackServerUrl,
            themeMode = ThemeMode.entries.find { it.name == preferences[THEME_MODE] } ?: defaults.themeMode,
            autoBookmark = preferences[AUTO_BOOKMARK] ?: defaults.autoBookmark,
            playbackSpeed = preferences[PLAYBACK_SPEED] ?: defaults.playbackSpeed,
            playbackPitch = preferences[PLAYBACK_PITCH] ?: defaults.playbackPitch,
            readerFontSizeSp = preferences[READER_FONT_SIZE] ?: defaults.readerFontSizeSp,
        )
    }

    private companion object {
        val PRIMARY_URL = stringPreferencesKey("primary_server_url")
        val FALLBACK_URL = stringPreferencesKey("fallback_server_url")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val AUTO_BOOKMARK = booleanPreferencesKey("auto_bookmark")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val PLAYBACK_PITCH = floatPreferencesKey("playback_pitch")
        val READER_FONT_SIZE = floatPreferencesKey("reader_font_size_sp")
    }
}
