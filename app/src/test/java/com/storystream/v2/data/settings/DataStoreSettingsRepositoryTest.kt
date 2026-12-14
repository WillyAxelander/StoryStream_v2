package com.storystream.v2.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.storystream.v2.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class DataStoreSettingsRepositoryTest {
    /** In memory, to keep these tests off the file system. */
    private class FakeDataStore : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    private val repository = DataStoreSettingsRepository(FakeDataStore())

    @Test
    fun `starts with the defaults`() = runTest {
        assertEquals(AppSettings(), repository.settingsFlow.first())
    }

    @Test
    fun `saves every setting and normalizes urls`() = runTest {
        repository.updateServerUrls(" 192.168.1.50:7860/ ", "")
        repository.setThemeMode(ThemeMode.DARK)
        repository.setAutoBookmark(false)

        assertEquals(
            AppSettings("http://192.168.1.50:7860", "", ThemeMode.DARK, autoBookmark = false),
            repository.settingsFlow.first(),
        )
    }

    @Test
    fun `saves playback speed, pitch and reader font size`() = runTest {
        repository.setPlaybackSpeed(1.25f)
        repository.setPlaybackPitch(0.9f)
        repository.setReaderFontSizeSp(22f)

        assertEquals(
            AppSettings(playbackSpeed = 1.25f, playbackPitch = 0.9f, readerFontSizeSp = 22f),
            repository.settingsFlow.first(),
        )
    }

    @Test
    fun `clamps playback and reading values to their ranges`() = runTest {
        repository.setPlaybackSpeed(9f)
        repository.setPlaybackPitch(0.1f)
        repository.setReaderFontSizeSp(40f)

        assertEquals(
            AppSettings(playbackSpeed = 2.5f, playbackPitch = 0.8f, readerFontSizeSp = 26f),
            repository.settingsFlow.first(),
        )
    }
}
