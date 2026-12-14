package com.storystream.v2.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.storystream.v2.StoryStreamApplication
import com.storystream.v2.data.ServerStatusMonitor
import com.storystream.v2.data.settings.SettingsRepository
import com.storystream.v2.domain.ServerStatus
import com.storystream.v2.ui.components.MiniPlayerState
import com.storystream.v2.ui.theme.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class MainUiState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val serverStatus: ServerStatus = ServerStatus.NOT_CONFIGURED,
    val miniPlayer: MiniPlayerState = MiniPlayerState(),
)

/** App-wide state for the root shell. */
class MainViewModel(
    settingsRepository: SettingsRepository,
    private val serverStatusMonitor: ServerStatusMonitor,
) : ViewModel() {
    val uiState: StateFlow<MainUiState> = combine(
        settingsRepository.settingsFlow,
        serverStatusMonitor.connectionInfo,
    ) { settings, connection ->
        MainUiState(themeMode = settings.themeMode, serverStatus = connection.status)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

    fun refreshServerStatus() = serverStatusMonitor.triggerRefresh()

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as StoryStreamApplication).container
                MainViewModel(container.settingsRepository, container.serverStatusMonitor)
            }
        }
    }
}
