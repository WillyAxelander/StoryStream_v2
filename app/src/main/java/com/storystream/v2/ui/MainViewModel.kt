package com.storystream.v2.ui

import androidx.lifecycle.ViewModel
import com.storystream.v2.domain.ServerStatus
import com.storystream.v2.ui.components.MiniPlayerState
import com.storystream.v2.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MainUiState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val serverStatus: ServerStatus = ServerStatus.NOT_CONFIGURED,
    val miniPlayer: MiniPlayerState = MiniPlayerState(),
)

/** App-wide state for the root shell. Nothing writes to it until settings and playback exist. */
class MainViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()
}
