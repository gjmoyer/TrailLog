package com.traillog.core.domain.repository

import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.ActivityPhoto
import com.traillog.core.domain.model.Checkpoint
import com.traillog.core.domain.model.GeoPoint
import com.traillog.core.domain.model.TrackPoint
import com.traillog.core.domain.model.Weather
import com.traillog.core.domain.settings.AppSettings
import com.traillog.core.domain.settings.DistanceUnits
import com.traillog.core.domain.settings.ThemeMode
import kotlinx.coroutines.flow.Flow

interface ActivityRepository {
    fun observeActivities(): Flow<List<Activity>>

    suspend fun getActivity(id: Long): Activity?

    suspend fun getTrackPoints(activityId: Long): List<TrackPoint>

    /** Decimated points for sparklines. At most [maxPoints] rows are read. */
    suspend fun getSparklinePoints(activityId: Long, maxPoints: Int = 60): List<GeoPoint>

    suspend fun getPhotos(activityId: Long): List<ActivityPhoto>

    suspend fun getCheckpoints(activityId: Long): List<Checkpoint>

    suspend fun insertActivity(activity: Activity): Long

    /** Inserts an activity and its track points in one transaction. */
    suspend fun insertActivityWithPoints(activity: Activity, points: List<TrackPoint>): Long

    suspend fun updateActivity(activity: Activity)

    suspend fun appendTrackPoints(points: List<TrackPoint>)

    suspend fun addPhoto(photo: ActivityPhoto): Long

    suspend fun addCheckpoint(checkpoint: Checkpoint): Long

    suspend fun deleteActivity(id: Long)

    suspend fun countActivities(): Int

    suspend fun getWeather(activityId: Long): Weather?

    suspend fun saveWeather(weather: Weather)
}

interface SettingsRepository {
    val settings: Flow<AppSettings>

    suspend fun setThemeMode(mode: ThemeMode)

    suspend fun setDynamicColor(enabled: Boolean)

    suspend fun setUnits(units: DistanceUnits)

    suspend fun setSimulatorEnabled(enabled: Boolean)

    suspend fun setBiometricLockEnabled(enabled: Boolean)

    suspend fun setSamplesSeeded(seeded: Boolean)
}

/** Port for weather data. The data layer implements it with the Open-Meteo API. */
interface WeatherRepository {
    suspend fun weatherFor(activity: Activity, start: GeoPoint): Result<Weather>
}

/** Port for reverse geocoding. The data layer implements it with Nominatim. */
interface PlaceRepository {
    suspend fun placeNameFor(point: GeoPoint): Result<String?>
}

/**
 * Port for device location. The Android app implements it with Fused
 * Location and a LocationManager fallback, so domain and data code never
 * depend on Play Services.
 */
interface LocationProvider {
    fun locationUpdates(): Flow<GeoPoint>

    suspend fun currentLocation(): GeoPoint?
}

/**
 * Port for background scheduling. The Android app implements it with
 * WorkManager, keeping the shared layers free of Android APIs.
 */
interface SyncScheduler {
    fun enqueueActivityProcessing(activityId: Long)

    fun enqueuePeriodicSync()
}

/**
 * Port for Health Connect. Implemented in the Android app layer because
 * Health Connect only exists on Android.
 */
interface HealthPort {
    suspend fun isAvailable(): Boolean

    suspend fun hasWorkoutPermissions(): Boolean

    suspend fun writeWorkout(activity: Activity): Boolean

    /** Removes the session [writeWorkout] stored for [activityId], if any. */
    suspend fun deleteWorkout(activityId: Long): Boolean = false

    suspend fun todaySteps(): Long?
}
