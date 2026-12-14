package com.storystream.v2.data.generation

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.storystream.v2.MainActivity
import com.storystream.v2.R
import com.storystream.v2.StoryStreamApplication

private const val TAG = "AudioGeneration"
private const val CHANNEL_ID = "audio_generation"

/** Media3 uses 1001 for the playback notification. */
private const val NOTIFICATION_ID = 2001

private const val ACTION_START = "com.storystream.v2.generation.START"
private const val ACTION_STOP = "com.storystream.v2.generation.STOP"
private const val ACTION_REQUEST_STOP = "com.storystream.v2.generation.REQUEST_STOP"

private const val EXTRA_TITLE = "title"
private const val EXTRA_BODY = "body"
private const val EXTRA_COMPLETED = "completed"
private const val EXTRA_TOTAL = "total"

/** Drives [AudioGenerationService] and its notification. */
class AndroidGenerationForegroundController(context: Context) : GenerationForegroundController {
    private val context = context.applicationContext
    private val notifications = this.context.getSystemService(NotificationManager::class.java)

    override fun start(title: String, body: String, completed: Int, total: Int) {
        val intent = intent(ACTION_START)
            .putExtra(EXTRA_TITLE, title)
            .putExtra(EXTRA_BODY, body)
            .putExtra(EXTRA_COMPLETED, completed)
            .putExtra(EXTRA_TOTAL, total)
        // Refused if the app is in the background; generation then runs while the process lives.
        runCatching { ContextCompat.startForegroundService(context, intent) }
            .onFailure { Log.w(TAG, "Could not start the generation service", it) }
    }

    override fun update(title: String, body: String, completed: Int, total: Int, isSoftStopping: Boolean) {
        createChannel(context)
        notifications.notify(
            NOTIFICATION_ID,
            buildNotification(context, title, body, completed, total, isSoftStopping),
        )
    }

    /** Sent as a command, so that it cannot overtake a start that is still pending. */
    override fun stop() {
        runCatching { context.startService(intent(ACTION_STOP)) }
            .onFailure { Log.w(TAG, "Could not stop the generation service", it) }
        notifications.cancel(NOTIFICATION_ID)
    }

    private fun intent(action: String) = Intent(context, AudioGenerationService::class.java).setAction(action)
}

/** Holds the process in the foreground; the work itself is in [OfflineGenerationManager]. */
class AudioGenerationService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null

    private val manager: OfflineGenerationManager
        get() = (application as StoryStreamApplication).container.offlineGenerationManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> enterForeground(intent)
            ACTION_REQUEST_STOP -> {
                manager.requestStop()
                // A button on a notification that outlived its generation.
                if (!manager.progress.value.isRunning) stopSelf(startId)
            }
            else -> {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                releaseWakeLock()
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    /** Android 15 limits how long a data sync service may run. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        manager.abort()
        stopSelf()
    }

    override fun onDestroy() {
        releaseWakeLock()
        super.onDestroy()
    }

    private fun enterForeground(intent: Intent) {
        createChannel(this)
        val notification = buildNotification(
            context = this,
            title = intent.getStringExtra(EXTRA_TITLE).orEmpty(),
            body = intent.getStringExtra(EXTRA_BODY).orEmpty(),
            completed = intent.getIntExtra(EXTRA_COMPLETED, 0),
            total = intent.getIntExtra(EXTRA_TOTAL, 0),
            isSoftStopping = false,
        )
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
        } catch (error: RuntimeException) {
            Log.w(TAG, "Could not enter the foreground", error)
            stopSelf()
            return
        }
        acquireWakeLock()
    }

    /** Without it the CPU sleeps between requests once the screen is off. */
    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "storystream:generation")
            .apply { acquire(WAKE_LOCK_TIMEOUT_MILLIS) }
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    private companion object {
        const val WAKE_LOCK_TIMEOUT_MILLIS = 6 * 60 * 60 * 1000L
    }
}

private fun createChannel(context: Context) {
    val channel = NotificationChannel(
        CHANNEL_ID,
        context.getString(R.string.generation_channel_name),
        NotificationManager.IMPORTANCE_LOW,
    )
    context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
}

private fun buildNotification(
    context: Context,
    title: String,
    body: String,
    completed: Int,
    total: Int,
    isSoftStopping: Boolean,
): Notification {
    val immutable = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    val openApp = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        immutable,
    )
    val requestStop = PendingIntent.getService(
        context,
        1,
        Intent(context, AudioGenerationService::class.java).setAction(ACTION_REQUEST_STOP),
        immutable,
    )
    val stopLabel = if (isSoftStopping) R.string.generation_abort else R.string.generation_stop_after_chapter
    return NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle(title)
        .setContentText(body)
        .setProgress(total, completed, total == 0)
        .setContentIntent(openApp)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .addAction(0, context.getString(stopLabel), requestStop)
        .build()
}
