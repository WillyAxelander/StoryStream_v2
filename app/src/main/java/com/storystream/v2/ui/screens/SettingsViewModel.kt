package com.storystream.v2.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.storystream.v2.StoryStreamApplication
import com.storystream.v2.data.ServerStatusMonitor
import com.storystream.v2.data.library.BookRepository
import com.storystream.v2.data.settings.AppSettings
import com.storystream.v2.data.settings.SettingsRepository
import com.storystream.v2.data.settings.UrlNormalizer
import com.storystream.v2.data.storage.LiveCacheManager
import com.storystream.v2.data.tts.ServerConnectionInfo
import com.storystream.v2.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val serverStatusMonitor: ServerStatusMonitor,
    private val liveCacheManager: LiveCacheManager,
    bookRepository: BookRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    /** Null until the first load. */
    val libraryAudioBytes: StateFlow<Long?> = bookRepository.observeTotalLibraryAudioBytes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val settings: StateFlow<AppSettings> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    val connectionInfo: StateFlow<ServerConnectionInfo> = serverStatusMonitor.connectionInfo

    // Text field contents are Compose state, not a flow, so that typing never lags or moves the cursor.
    var primaryUrl by mutableStateOf(savedState[KEY_PRIMARY] ?: "")
        private set
    var fallbackUrl by mutableStateOf(savedState[KEY_FALLBACK] ?: "")
        private set

    /** False until the saved URLs are in the fields, so that saving cannot wipe them. */
    var isLoaded by mutableStateOf(false)
        private set
    var isTesting by mutableStateOf(false)
        private set
    var cacheSizeBytes by mutableStateOf<Long?>(null)
        private set

    init {
        viewModelScope.launch {
            val saved = settingsRepository.settingsFlow.first()
            // Restored or already typed drafts win over what is saved.
            if (KEY_PRIMARY !in savedState) primaryUrl = saved.primaryServerUrl
            if (KEY_FALLBACK !in savedState) fallbackUrl = saved.fallbackServerUrl
            isLoaded = true
        }
        viewModelScope.launch { refreshCacheSize() }
    }

    fun onPrimaryUrlChange(value: String) {
        primaryUrl = value
        savedState[KEY_PRIMARY] = value
    }

    fun onFallbackUrlChange(value: String) {
        fallbackUrl = value
        savedState[KEY_FALLBACK] = value
    }

    fun saveAndTest() {
        if (!isLoaded || isTesting || isMalformed(primaryUrl) || isMalformed(fallbackUrl)) return
        onPrimaryUrlChange(UrlNormalizer.normalize(primaryUrl))
        onFallbackUrlChange(UrlNormalizer.normalize(fallbackUrl))
        isTesting = true
        viewModelScope.launch {
            try {
                settingsRepository.updateServerUrls(primaryUrl, fallbackUrl)
                serverStatusMonitor.refreshNow()
            } finally {
                isTesting = false
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun setAutoBookmark(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoBookmark(enabled) }
    }

    fun clearCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { liveCacheManager.clearCache() }
            refreshCacheSize()
        }
    }

    private suspend fun refreshCacheSize() {
        cacheSizeBytes = withContext(Dispatchers.IO) { liveCacheManager.cacheSizeBytes() }
    }

    companion object {
        private const val KEY_PRIMARY = "primary_url_draft"
        private const val KEY_FALLBACK = "fallback_url_draft"

        fun isMalformed(input: String): Boolean {
            val url = UrlNormalizer.normalize(input)
            return url.isNotEmpty() && !UrlNormalizer.isValidHttpUrl(url)
        }

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as StoryStreamApplication).container
                SettingsViewModel(
                    container.settingsRepository,
                    container.serverStatusMonitor,
                    container.liveCacheManager,
                    container.bookRepository,
                    createSavedStateHandle(),
                )
            }
        }
    }
}
