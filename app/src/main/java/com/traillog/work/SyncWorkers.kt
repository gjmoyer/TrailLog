package com.traillog.work

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.traillog.MainActivity
import com.traillog.R
import com.traillog.TrailLogApplication
import com.traillog.core.domain.format.Formatters
import com.traillog.core.domain.repository.ActivityRepository
import com.traillog.core.domain.repository.HealthPort
import com.traillog.core.domain.repository.PlaceRepository
import com.traillog.core.domain.repository.SettingsRepository
import com.traillog.core.domain.repository.SyncScheduler
import com.traillog.core.domain.repository.WeatherRepository
import com.traillog.widget.TrailLogWidget
import com.traillog.widget.WidgetStateStore
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.flow.first
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.concurrent.TimeUnit

/**
 * Runs after an activity finishes: fills in the place name, fetches and
 * caches weather, writes the workout to Health Connect when permitted, and
 * refreshes the home widget. Network work is constrained to connectivity.
 */
class ActivityProcessingWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params), KoinComponent {

    private val activityRepository: ActivityRepository by inject()
    private val placeRepository: PlaceRepository by inject()
    private val weatherRepository: WeatherRepository by inject()
    private val healthPort: HealthPort by inject()
    private val settingsRepository: SettingsRepository by inject()

    override suspend fun doWork(): Result {
        val activityId = inputData.getLong(KEY_ACTIVITY_ID, -1L)
        if (activityId < 0L) return Result.failure()

        val activity = activityRepository.getActivity(activityId) ?: return Result.success()
        val points = activityRepository.getTrackPoints(activityId)
        val firstPoint = points.firstOrNull()?.point

        var updated = activity
        var placeFailed = false
        var weatherFailed = false
        if (firstPoint != null) {
            if (activity.placeName == null) {
                val placeResult = placeRepository.placeNameFor(firstPoint)
                val placeName = placeResult.getOrNull()
                if (placeName != null) {
                    updated = activity.copy(placeName = placeName)
                    activityRepository.updateActivity(updated)
                } else {
                    placeFailed = placeResult.isFailure
                }
            }
            val weatherResult = weatherRepository.weatherFor(updated, firstPoint)
            weatherFailed = weatherResult.isFailure
        }

        runCatching { healthPort.writeWorkout(updated) }
        val units = settingsRepository.settings.first().units
        WidgetStateStore.recordLastActivity(
            context = applicationContext,
            activityId = updated.id,
            title = updated.title,
            typeLabel = updated.type.label,
            distanceText = Formatters.formatDistance(updated.distanceMeters, units),
            distanceMeters = updated.distanceMeters
        )
        runCatching { TrailLogWidget().updateAll(applicationContext) }

        notifyProcessed(updated.title, updated.id, weatherUnavailable = weatherFailed)
        return if ((placeFailed || weatherFailed) && runAttemptCount < 2) {
            Result.retry()
        } else {
            Result.success()
        }
    }

    private fun notifyProcessed(title: String, activityId: Long, weatherUnavailable: Boolean) {
        val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = "traillog://activity/$activityId".toUri()
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            activityId.toInt(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(
            applicationContext,
            TrailLogApplication.SYNC_CHANNEL_ID
        )
            .setSmallIcon(R.drawable.ic_stat_traillog)
            .setContentTitle(title)
            .setContentText(
                if (weatherUnavailable) {
                    "Your activity is ready. Weather is unavailable right now. Tap to view your route."
                } else {
                    "Your activity is ready. Tap to view route, photos, and weather."
                }
            )
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        try {
            NotificationManagerCompat.from(applicationContext)
                .notify(PROCESSED_NOTIFICATION_ID_BASE + activityId.toInt(), notification)
        } catch (_: SecurityException) {
            // Notifications were revoked between the check and posting.
        }
    }

    companion object {
        const val KEY_ACTIVITY_ID = "activity_id"
        private const val PROCESSED_NOTIFICATION_ID_BASE = 3000
    }
}

/** Periodic housekeeping: refresh weather for the latest activity and backfill its place name. */
class PeriodicSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params), KoinComponent {

    private val activityRepository: ActivityRepository by inject()
    private val weatherRepository: WeatherRepository by inject()
    private val placeRepository: PlaceRepository by inject()

    override suspend fun doWork(): Result {
        val candidates = activityRepository.observeActivities().first()
            .filter { it.status.name == "COMPLETED" }
            .take(5)
        if (candidates.isEmpty()) return Result.success()

        var weatherDone = false
        var enriched = 0
        for (candidate in candidates) {
            if (enriched >= 3 && weatherDone) break
            val points = activityRepository.getTrackPoints(candidate.id)
            val firstPoint = points.firstOrNull()?.point ?: continue

            var updated = candidate
            if (candidate.placeName == null) {
                val placeName = placeRepository.placeNameFor(firstPoint).getOrNull()
                if (placeName != null) {
                    updated = candidate.copy(placeName = placeName)
                    activityRepository.updateActivity(updated)
                    enriched++
                }
            }
            if (!weatherDone) {
                weatherRepository.weatherFor(updated, firstPoint)
                weatherDone = true
            }
        }
        return Result.success()
    }
}

/** WorkManager implementation of the domain [SyncScheduler] port. */
class SyncSchedulerImpl(
    private val appContext: Context
) : SyncScheduler {

    override fun enqueueActivityProcessing(activityId: Long) {
        val request = OneTimeWorkRequestBuilder<ActivityProcessingWorker>()
            .setInputData(workDataOf(ActivityProcessingWorker.KEY_ACTIVITY_ID to activityId))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(TAG_PROCESSING)
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            "$UNIQUE_PROCESSING_PREFIX$activityId",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    override fun enqueuePeriodicSync() {
        val request = PeriodicWorkRequestBuilder<PeriodicSyncWorker>(12, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    private companion object {
        const val TAG_PROCESSING = "activity_processing"
        const val UNIQUE_PROCESSING_PREFIX = "processing_"
        const val UNIQUE_PERIODIC = "periodic_weather_sync"
    }
}
