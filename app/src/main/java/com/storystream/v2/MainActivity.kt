package com.storystream.v2

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.storystream.v2.ui.MainViewModel
import com.storystream.v2.ui.StoryStreamApp
import com.storystream.v2.ui.theme.StoryStreamTheme
import com.storystream.v2.ui.theme.isDark

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels { MainViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val darkTheme = state.themeMode.isDark(isSystemInDarkTheme())

            // Re-applied whenever the in-app theme changes, so bar icons follow the app, not the OS.
            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme },
                    navigationBarStyle = SystemBarStyle.auto(LightNavScrim, DarkNavScrim) { darkTheme },
                )
                onDispose {}
            }

            StoryStreamTheme(themeMode = state.themeMode) {
                StoryStreamApp(
                    serverStatus = state.serverStatus,
                    miniPlayer = state.miniPlayer,
                    onServerStatusClick = viewModel::refreshServerStatus,
                    onMiniPlayerPlayPause = viewModel::onMiniPlayerPlayPause,
                    onMiniPlayerExpand = viewModel::onMiniPlayerExpand,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // The network may have changed while away, e.g. from home Wi-Fi to Tailscale.
        viewModel.refreshServerStatus()
    }

    private companion object {
        // Only visible behind 3-button navigation on older Android versions.
        val LightNavScrim = Color.argb(0xE6, 0xFF, 0xFF, 0xFF)
        val DarkNavScrim = Color.argb(0x80, 0x0E, 0x11, 0x17)
    }
}
