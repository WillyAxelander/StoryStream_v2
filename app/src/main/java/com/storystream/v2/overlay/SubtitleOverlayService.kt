package com.storystream.v2.overlay

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.input.InputManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.storystream.v2.MainActivity
import com.storystream.v2.R
import com.storystream.v2.StoryStreamApplication
import com.storystream.v2.data.AppContainer
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Draws the subtitle strip over other apps. Unlocked, it can be dragged up and down and a tap shows
 * its buttons; locked, touches pass through and it is controlled from its notification.
 */
class SubtitleOverlayService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var follow: Job? = null

    private var root: FrameLayout? = null
    private var ticker: SubtitleTickerView? = null
    private var buttons: LinearLayout? = null
    private var isLocked = false

    private val container: AppContainer
        get() = (application as StoryStreamApplication).container

    private val windowManager: WindowManager
        get() = getSystemService(WindowManager::class.java)

    private val notifications: NotificationManager
        get() = getSystemService(NotificationManager::class.java)

    private val hideButtons = Runnable { buttons?.visibility = View.GONE }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SHOW -> if (root == null && !attach()) dismiss(startId)
            // A button on a notification that outlived its overlay only clears it.
            ACTION_LOCK -> if (root != null) applyLock(true) else dismiss(startId)
            ACTION_UNLOCK -> if (root != null) applyLock(false) else dismiss(startId)
            else -> dismiss(startId)
        }
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val view = root ?: return
        val params = view.layoutParams as WindowManager.LayoutParams
        params.y = params.y.coerceIn(0, maxTop())
        windowManager.updateViewLayout(view, params)
    }

    override fun onDestroy() {
        detach()
        scope.cancel()
        super.onDestroy()
    }

    private fun dismiss(startId: Int) {
        detach()
        stopSelf(startId)
    }

    private fun attach(): Boolean {
        if (!container.subtitleOverlayController.hasPermission()) return false
        val engine = container.streamingTtsEngine
        val adapter = container.playbackAdapter

        val strip = SubtitleTickerView(this).apply {
            progressProvider = {
                val state = engine.state.value
                val duration = adapter.currentDurationMs()
                when {
                    state.isFinished -> 1f
                    state.isBuffering || duration <= 0L -> 0f
                    else -> adapter.currentPositionMs().toFloat() / duration
                }
            }
            setOnTouchListener(DragListener())
            setOnClickListener { toggleButtons() }
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            addView(button(R.string.subtitle_lock) { applyLock(true) })
            addView(button(R.string.subtitle_close) { container.subtitleOverlayController.hide() })
        }
        val frame = FrameLayout(this).apply {
            addView(strip, FrameLayout.LayoutParams(MATCH, MATCH))
            addView(
                row,
                FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.END).apply {
                    topMargin = dp(6)
                    marginEnd = dp(12)
                },
            )
        }

        val params = WindowManager.LayoutParams(
            MATCH,
            dp(HEIGHT_DP),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            UNLOCKED_FLAGS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            y = statusBarHeight() + dp(TOP_MARGIN_DP)
        }
        try {
            windowManager.addView(frame, params)
        } catch (error: RuntimeException) {
            Log.w(TAG, "Could not add the subtitle window", error)
            return false
        }
        root = frame
        ticker = strip
        buttons = row
        isLocked = false
        follow = scope.launch {
            engine.state.collect { strip.setSubtitle(SubtitleStripMath.extractContext(it)) }
        }
        publishState()
        return true
    }

    private fun detach() {
        follow?.cancel()
        follow = null
        root?.let {
            it.removeCallbacks(hideButtons)
            runCatching { windowManager.removeView(it) }
        }
        root = null
        ticker = null
        buttons = null
        isLocked = false
        notifications.cancel(NOTIFICATION_ID)
        container.subtitleOverlayController.onServiceState(visible = false, locked = false)
    }

    private fun applyLock(locked: Boolean) {
        val view = root ?: return
        isLocked = locked
        ticker?.isLocked = locked
        buttons?.visibility = View.GONE
        val params = view.layoutParams as WindowManager.LayoutParams
        params.flags = if (locked) {
            UNLOCKED_FLAGS or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            UNLOCKED_FLAGS
        }
        // Android 12 blocks touches that pass through an overlay more opaque than this.
        params.alpha = if (locked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch
        } else {
            1f
        }
        windowManager.updateViewLayout(view, params)
        publishState()
    }

    private fun publishState() {
        container.subtitleOverlayController.onServiceState(visible = true, locked = isLocked)
        showNotification()
    }

    private fun toggleButtons() {
        val row = buttons ?: return
        row.removeCallbacks(hideButtons)
        if (row.visibility == View.VISIBLE) {
            row.visibility = View.GONE
        } else {
            row.visibility = View.VISIBLE
            row.postDelayed(hideButtons, BUTTONS_VISIBLE_MILLIS)
        }
    }

    private fun button(label: Int, onClick: () -> Unit) = TextView(this).apply {
        setText(label)
        setTextColor(Color.WHITE)
        textSize = 12f
        setPadding(dp(14), dp(6), dp(14), dp(6))
        background = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(Color.argb(0xF2, 0x2A, 0x30, 0x3C))
        }
        layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(8) }
        setOnClickListener { onClick() }
    }

    private fun showNotification() {
        notifications.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.subtitle_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PENDING_FLAGS,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle(getString(R.string.subtitle_notification_title))
            .setContentText(
                getString(if (isLocked) R.string.subtitle_notification_locked else R.string.subtitle_notification_showing),
            )
            .setContentIntent(openApp)
            .setOngoing(true)
            .setSilent(true)
            .addAction(0, getString(R.string.subtitle_hide), command(ACTION_HIDE, 1))
            .addAction(
                0,
                getString(if (isLocked) R.string.subtitle_unlock else R.string.subtitle_lock),
                command(if (isLocked) ACTION_UNLOCK else ACTION_LOCK, 2),
            )
            .build()
        notifications.notify(NOTIFICATION_ID, notification)
    }

    private fun command(action: String, requestCode: Int): PendingIntent = PendingIntent.getService(
        this,
        requestCode,
        Intent(this, SubtitleOverlayService::class.java).setAction(action),
        PENDING_FLAGS,
    )

    private fun maxTop(): Int = (resources.displayMetrics.heightPixels - dp(HEIGHT_DP)).coerceAtLeast(0)

    @SuppressLint("DiscouragedApi", "InternalInsetResource")
    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else 0
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    /** Vertical dragging; a touch that stays put is a tap. */
    private inner class DragListener : View.OnTouchListener {
        private var downY = 0f
        private var startTop = 0
        private var dragging = false

        override fun onTouch(view: View, event: MotionEvent): Boolean {
            val window = root ?: return false
            val params = window.layoutParams as WindowManager.LayoutParams
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = event.rawY
                    startTop = params.y
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val delta = event.rawY - downY
                    if (abs(delta) > ViewConfiguration.get(view.context).scaledTouchSlop) dragging = true
                    if (dragging) {
                        params.y = (startTop + delta.roundToInt()).coerceIn(0, maxTop())
                        windowManager.updateViewLayout(window, params)
                    }
                }
                MotionEvent.ACTION_UP -> if (!dragging) view.performClick()
            }
            return true
        }
    }

    companion object {
        const val ACTION_SHOW = "com.storystream.v2.overlay.SHOW"
        const val ACTION_HIDE = "com.storystream.v2.overlay.HIDE"
        const val ACTION_LOCK = "com.storystream.v2.overlay.LOCK"
        const val ACTION_UNLOCK = "com.storystream.v2.overlay.UNLOCK"

        private const val TAG = "SubtitleOverlay"
        private const val CHANNEL_ID = "subtitle_overlay"
        private const val NOTIFICATION_ID = 3001

        private const val HEIGHT_DP = 68
        private const val TOP_MARGIN_DP = 48
        private const val BUTTONS_VISIBLE_MILLIS = 3_000L

        private const val MATCH = FrameLayout.LayoutParams.MATCH_PARENT
        private const val WRAP = FrameLayout.LayoutParams.WRAP_CONTENT
        private const val UNLOCKED_FLAGS = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        private const val PENDING_FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    }
}
