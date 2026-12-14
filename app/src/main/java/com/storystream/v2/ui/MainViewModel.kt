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
import com.storystream.v2.player.StreamingTtsEngine
import com.storystream.v2.ui.components.MiniPlayerState
import com.storystream.v2.ui.navigation.TopLevelDestination
import com.storystream.v2.ui.theme.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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
    private val streamingTtsEngine: StreamingTtsEngine,
) : ViewModel() {
    val miniPlayer: StateFlow<MiniPlayerState> = streamingTtsEngine.state
        .map { it.toMiniPlayerState() }
        .distinctUntilChanged()
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            streamingTtsEngine.state.value.toMiniPlayerState(),
        )

    val uiState: StateFlow<MainUiState> = combine(
        settingsRepository.settingsFlow,
        serverStatusMonitor.connectionInfo,
        miniPlayer,
    ) { settings, connection, player ->
        MainUiState(themeMode = settings.themeMode, serverStatus = connection.status, miniPlayer = player)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

    fun refreshServerStatus() = serverStatusMonitor.triggerRefresh()

    fun onMiniPlayerPlayPause() = streamingTtsEngine.togglePlayPause()

    /** Where tapping the mini-player leads. Until there is a full Player, that is the Live session. */
    fun onMiniPlayerExpand(): TopLevelDestination = TopLevelDestination.LIVE

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as StoryStreamApplication).container
                MainViewModel(
                    container.settingsRepository,
                    container.serverStatusMonitor,
                    container.streamingTtsEngine,
                )
            }
        }
    }
}
