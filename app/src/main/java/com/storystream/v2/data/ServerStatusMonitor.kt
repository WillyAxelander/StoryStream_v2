package com.storystream.v2.data

import com.storystream.v2.data.settings.SettingsRepository
import com.storystream.v2.data.tts.KokoroClient
import com.storystream.v2.data.tts.ServerConnectionInfo
import com.storystream.v2.domain.ServerStatus
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Keeps the reachability of the configured Kokoro server up to date. */
class ServerStatusMonitor(
    settingsRepository: SettingsRepository,
    private val kokoroClient: KokoroClient,
    private val scope: CoroutineScope,
) {
    private data class ServerUrls(val primary: String, val fallback: String)

    private class Check(val urls: ServerUrls, val result: Deferred<ServerConnectionInfo>)

    private val serverUrls: Flow<ServerUrls> = settingsRepository.settingsFlow
        .map { ServerUrls(it.primaryServerUrl, it.fallbackServerUrl) }
        .distinctUntilChanged()

    private val _connectionInfo = MutableStateFlow(ServerConnectionInfo(ServerStatus.NOT_CONFIGURED))
    val connectionInfo: StateFlow<ServerConnectionInfo> = _connectionInfo.asStateFlow()

    private val lock = Any()
    private var latestCheck: Check? = null

    init {
        scope.launch { serverUrls.collect { check(it) } }
    }

    suspend fun refreshNow(): ServerConnectionInfo = check(serverUrls.first()).await()

    fun triggerRefresh() {
        scope.launch { refreshNow() }
    }

    /**
     * Starts a check, or joins the one already running for the same URLs. Only the latest check
     * publishes, so a slow answer about old URLs cannot overwrite a newer one.
     */
    private fun check(urls: ServerUrls): Deferred<ServerConnectionInfo> = synchronized(lock) {
        val running = latestCheck
        if (running != null && running.urls == urls && !running.result.isCompleted) {
            running.result
        } else {
            start(urls)
        }
    }

    private fun start(urls: ServerUrls): Deferred<ServerConnectionInfo> {
        lateinit var check: Check
        // Lazy, so that `check` is assigned before the body can read it.
        val result = scope.async(start = CoroutineStart.LAZY) {
            val info = resolve(urls)
            synchronized(lock) {
                if (latestCheck === check) _connectionInfo.value = info
            }
            info
        }
        check = Check(urls, result)
        latestCheck = check
        if (urls.primary.isNotBlank() || urls.fallback.isNotBlank()) {
            _connectionInfo.value = ServerConnectionInfo(ServerStatus.CHECKING)
        }
        result.start()
        return result
    }

    private suspend fun resolve(urls: ServerUrls): ServerConnectionInfo = try {
        kokoroClient.resolveServer(urls.primary, urls.fallback)
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        // A failed check must not take the app down or leave the status stuck on "Checking".
        ServerConnectionInfo(ServerStatus.OFFLINE, errorMessage = error.message ?: "Check failed")
    }
}
