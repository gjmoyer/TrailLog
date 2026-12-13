package com.traillog.recording

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.traillog.MainActivity
import com.traillog.R
import com.traillog.TrailLogApplication
import com.traillog.core.domain.format.Formatters
import com.traillog.core.domain.repository.SettingsRepository
import com.traillog.core.domain.settings.DistanceUnits
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

/**
 * Location foreground service for live recording. Observes
 * [RecordingManager.state] and keeps a current notification, with working
 * Pause or Resume and Finish actions. Stops itself when the session ends.
 */
class RecordingService : Service() {

    private val recordingManager: RecordingManager by inject()
    private val settingsRepository: SettingsRepository by inject()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var units: DistanceUnits = DistanceUnits.METRIC

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundWithNotification(recordingManager.state.value)
        serviceScope.launch {
            settingsRepository.settings.collect { units = it.units }
        }
        serviceScope.launch {
            recordingManager.state
                .distinctUntilChanged { old, new ->
                    old.status == new.status &&
                        old.elapsedSeconds == new.elapsedSeconds &&
                        old.distanceMeters == new.distanceMeters &&
                        old.activityId == new.activityId
                }
                .collect { state ->
                    if (state.status == RecordingStatus.IDLE) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        NotificationCompatManager.notify(
                            this@RecordingService,
                            NOTIFICATION_ID,
                            buildNotification(state)
                        )
                    }
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> recordingManager.pause()
            ACTION_RESUME -> recordingManager.resume()
            ACTION_FINISH -> {
                serviceScope.launch { recordingManager.finish() }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep recording when the user swipes the task away; the foreground
        // notification is the way back in.
        super.onTaskRemoved(rootIntent)
    }

    private fun startForegroundWithNotification(state: RecordingState) {
        val notification = buildNotification(state)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(state: RecordingState): Notification {
        val paused = state.status == RecordingStatus.PAUSED
        val distance = Formatters.formatDistance(state.distanceMeters, units)
        val elapsed = Formatters.formatDuration(state.elapsedSeconds)
        val title = if (paused) {
            "Recording paused"
        } else {
            "Recording ${state.activityType.name.lowercase(Locale.US)}"
        }
        val text = buildString {
            append("$distance · $elapsed")
            if (state.simulatorActive) append(" · simulator demo points")
            if (paused) append(" · tap Resume to continue")
        }

        val openIntent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = DEEP_LINK_RECORD.toUri()
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            REQUEST_OPEN,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleAction = if (paused) ACTION_RESUME else ACTION_PAUSE
        val toggleLabel = if (paused) "Resume" else "Pause"
        val toggleIntent = PendingIntent.getService(
            this,
            REQUEST_TOGGLE,
            Intent(this, RecordingService::class.java).setAction(toggleAction),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val finishIntent = PendingIntent.getService(
            this,
            REQUEST_FINISH,
            Intent(this, RecordingService::class.java).setAction(ACTION_FINISH),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, TrailLogApplication.RECORDING_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_traillog)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .addAction(0, toggleLabel, toggleIntent)
            .addAction(0, "Finish", finishIntent)
            .build()
    }

    companion object {
        const val ACTION_PAUSE = "com.traillog.recording.PAUSE"
        const val ACTION_RESUME = "com.traillog.recording.RESUME"
        const val ACTION_FINISH = "com.traillog.recording.FINISH"
        const val DEEP_LINK_RECORD = "traillog://record"

        private const val NOTIFICATION_ID = 1001
        private const val REQUEST_OPEN = 2001
        private const val REQUEST_TOGGLE = 2002
        private const val REQUEST_FINISH = 2003

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, RecordingService::class.java)
            )
        }
    }
}

/** Small wrapper so the service file stays focused on service work. */
private object NotificationCompatManager {
    fun notify(context: Context, id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        try {
            androidx.core.app.NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // Notifications were revoked between the check and posting.
        }
    }
}
