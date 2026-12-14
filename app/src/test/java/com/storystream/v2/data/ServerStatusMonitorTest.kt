package com.storystream.v2.data

import com.storystream.v2.data.settings.AppSettings
import com.storystream.v2.data.settings.SettingsRepository
import com.storystream.v2.data.tts.HealthCheckResult
import com.storystream.v2.data.tts.KokoroClient
import com.storystream.v2.data.tts.ServerConnectionInfo
import com.storystream.v2.data.tts.SynthesizedAudio
import com.storystream.v2.domain.ServerStatus
import com.storystream.v2.ui.theme.ThemeMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ServerStatusMonitorTest {
    private class FakeSettings : SettingsRepository {
        override val settingsFlow = MutableStateFlow(AppSettings(primaryServerUrl = "http://old"))

        override suspend fun updateServerUrls(primaryUrl: String, fallbackUrl: String) =
            settingsFlow.update { it.copy(primaryServerUrl = primaryUrl, fallbackServerUrl = fallbackUrl) }

        override suspend fun setThemeMode(mode: ThemeMode) = settingsFlow.update { it.copy(themeMode = mode) }

        override suspend fun setAutoBookmark(enabled: Boolean) =
            settingsFlow.update { it.copy(autoBookmark = enabled) }

        override suspend fun setPlaybackSpeed(speed: Float) = settingsFlow.update { it.copy(playbackSpeed = speed) }

        override suspend fun setPlaybackPitch(pitch: Float) = settingsFlow.update { it.copy(playbackPitch = pitch) }

        override suspend fun setReaderFontSizeSp(sizeSp: Float) =
            settingsFlow.update { it.copy(readerFontSizeSp = sizeSp) }
    }

    /** Each check stays pending until the test answers it. */
    private class FakeClient : KokoroClient {
        val checks = mutableListOf<Pair<String, CompletableDeferred<ServerConnectionInfo>>>()

        override suspend fun resolveServer(primaryUrl: String, fallbackUrl: String): ServerConnectionInfo {
            val answer = CompletableDeferred<ServerConnectionInfo>()
            checks += primaryUrl to answer
            return answer.await()
        }

        override suspend fun checkHealth(baseUrl: String): HealthCheckResult = error("unused")

        override suspend fun synthesize(text: String, primaryUrl: String, fallbackUrl: String): SynthesizedAudio =
            error("unused")
    }

    private val settings = FakeSettings()
    private val client = FakeClient()
    private val online = ServerConnectionInfo(ServerStatus.ONLINE)
    private val offline = ServerConnectionInfo(ServerStatus.OFFLINE)

    @Test
    fun `checks only when the urls change`() = runTest {
        val monitor = ServerStatusMonitor(settings, client, backgroundScope)
        runCurrent()
        assertEquals(ServerStatus.CHECKING, monitor.connectionInfo.value.status)
        client.checks.single().second.complete(online)
        runCurrent()

        settings.setThemeMode(ThemeMode.DARK)
        runCurrent()

        assertEquals(1, client.checks.size)
        assertEquals(online, monitor.connectionInfo.value)
    }

    @Test
    fun `a late answer for old urls is ignored`() = runTest {
        val monitor = ServerStatusMonitor(settings, client, backgroundScope)
        runCurrent()

        settings.updateServerUrls("http://new", "")
        runCurrent()
        assertEquals(listOf("http://old", "http://new"), client.checks.map { it.first })
        client.checks[1].second.complete(online)
        client.checks[0].second.complete(offline)
        runCurrent()

        assertEquals(online, monitor.connectionInfo.value)
    }

    @Test
    fun `concurrent refreshes share one check`() = runTest {
        val monitor = ServerStatusMonitor(settings, client, backgroundScope)
        runCurrent()

        monitor.triggerRefresh()
        runCurrent()

        assertEquals(1, client.checks.size)
    }
}
