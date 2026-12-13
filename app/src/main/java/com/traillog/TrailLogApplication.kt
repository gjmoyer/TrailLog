package com.traillog

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.util.Log
import com.traillog.core.data.di.dataModule
import com.traillog.core.data.repository.SeedData
import com.traillog.core.domain.model.ActivityStatus
import com.traillog.core.domain.model.TrackMath
import com.traillog.core.domain.repository.ActivityRepository
import com.traillog.core.domain.repository.SettingsRepository
import com.traillog.core.domain.repository.SyncScheduler
import java.io.File
import com.traillog.di.appModule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import org.koin.core.logger.Level

class TrailLogApplication : Application() {

    private val activityRepository: ActivityRepository by inject()
    private val settingsRepository: SettingsRepository by inject()
    private val syncScheduler: SyncScheduler by inject()

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidLogger(if (BuildConfig.DEBUG) Level.DEBUG else Level.ERROR)
            androidContext(this@TrailLogApplication)
            modules(dataModule, appModule)
        }
        createNotificationChannels()
        runCatching { syncScheduler.enqueuePeriodicSync() }
        applicationScope.launch {
            try {
                if (!settingsRepository.settings.first().samplesSeeded) {
                    SeedData.seedIfEmpty(
                        activityRepository,
                        System.currentTimeMillis()
                    )
                    settingsRepository.setSamplesSeeded(true)
                }
                finalizeOrphanedRecordings()
                runCatching { sweepOrphanPhotos() }
                    .onFailure { error ->
                        Log.e("TrailLog", "Orphan photo sweep failed", error)
                    }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e("TrailLog", "Failed to seed sample activities", error)
            }
        }
    }

    /**
     * A cold process start means any IN_PROGRESS row was orphaned by process
     * death (live session state is in memory). Finalize it from its stored
     * points so history never shows a phantom recording.
     */
    private suspend fun finalizeOrphanedRecordings() {
        val inProgress = activityRepository.observeActivities().first()
            .filter { it.status == ActivityStatus.IN_PROGRESS }
        inProgress.forEach { activity ->
            val points = activityRepository.getTrackPoints(activity.id)
            if (points.isEmpty()) {
                activityRepository.deleteActivity(activity.id)
            } else {
                val stats = TrackMath.computeStats(
                    points.map { it.point },
                    activity.startEpochMillis,
                    null
                )
                activityRepository.updateActivity(
                    activity.copy(
                        endEpochMillis = points.last().point.recordedAtEpochMillis,
                        distanceMeters = stats.distanceMeters,
                        elevationGainMeters = stats.elevationGainMeters,
                        elapsedSeconds = stats.elapsedSeconds,
                        status = ActivityStatus.COMPLETED
                    )
                )
            }
        }
    }

    /**
     * Deletes photo files that no activity references (left behind by
     * deletes, discards, or a save that failed after the file was written).
     */
    private suspend fun sweepOrphanPhotos() {
        val dir = File(filesDir, "photos")
        val files = dir.listFiles()?.toList().orEmpty()
        if (files.isEmpty()) return
        val referenced = activityRepository.observeActivities().first()
            .flatMap { activity -> activityRepository.getPhotos(activity.id) }
            .map { it.filePath }
            .toSet()
        files.forEach { file ->
            if (file.absolutePath !in referenced) {
                file.delete()
            }
        }
    }

    private fun createNotificationChannels() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val recording = NotificationChannel(
            RECORDING_CHANNEL_ID,
            "Recording",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows while an activity is being recorded"
            setShowBadge(false)
        }
        val sync = NotificationChannel(
            SYNC_CHANNEL_ID,
            "Activity processing",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Finished activity processing and weather updates"
        }
        manager.createNotificationChannel(recording)
        manager.createNotificationChannel(sync)
    }

    companion object {
        const val RECORDING_CHANNEL_ID = "recording"
        const val SYNC_CHANNEL_ID = "activity_processing"
    }
}
