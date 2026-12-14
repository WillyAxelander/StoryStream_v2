package com.storystream.v2.overlay

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The app's handle on [SubtitleOverlayService]. */
class SubtitleOverlayController(context: Context) {
    private val appContext = context.applicationContext

    private val _isVisible = MutableStateFlow(false)
    val isVisible: StateFlow<Boolean> = _isVisible.asStateFlow()

    private val _isLocked = MutableStateFlow(false)
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    fun hasPermission(): Boolean = Settings.canDrawOverlays(appContext)

    fun createPermissionIntent(): Intent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${appContext.packageName}"),
    )

    /** Does nothing without the overlay permission. */
    fun show() {
        if (hasPermission()) send(SubtitleOverlayService.ACTION_SHOW)
    }

    fun hide() {
        if (_isVisible.value) send(SubtitleOverlayService.ACTION_HIDE)
    }

    fun toggle() = if (_isVisible.value) hide() else show()

    fun setLocked(locked: Boolean) {
        if (!_isVisible.value) return
        send(if (locked) SubtitleOverlayService.ACTION_LOCK else SubtitleOverlayService.ACTION_UNLOCK)
    }

    internal fun onServiceState(visible: Boolean, locked: Boolean) {
        _isVisible.value = visible
        _isLocked.value = locked
    }

    private fun send(action: String) {
        val intent = Intent(appContext, SubtitleOverlayService::class.java).setAction(action)
        // Refused if the app is in the background; the overlay's own buttons still work then.
        runCatching { appContext.startService(intent) }
            .onFailure { Log.w("SubtitleOverlay", "Could not reach the subtitle service", it) }
    }
}
