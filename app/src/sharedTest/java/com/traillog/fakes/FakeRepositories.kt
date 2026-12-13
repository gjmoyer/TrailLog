package com.traillog.fakes

import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.ActivityPhoto
import com.traillog.core.domain.model.Checkpoint
import com.traillog.core.domain.model.GeoPoint
import com.traillog.core.domain.model.TrackPoint
import com.traillog.core.domain.model.Weather
import com.traillog.core.domain.repository.ActivityRepository
import com.traillog.core.domain.repository.LocationProvider
import com.traillog.core.domain.repository.SettingsRepository
import com.traillog.core.domain.repository.SyncScheduler
import com.traillog.core.domain.repository.WeatherRepository
import com.traillog.core.domain.settings.AppSettings
import com.traillog.core.domain.settings.DistanceUnits
import com.traillog.core.domain.settings.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

class FakeActivityRepository : ActivityRepository {
    val activities = MutableStateFlow<List<Activity>>(emptyList())
    val pointsByActivity = mutableMapOf<Long, MutableList<TrackPoint>>()
    val photosByActivity = mutableMapOf<Long, MutableList<ActivityPhoto>>()
    val checkpointsByActivity = mutableMapOf<Long, MutableList<Checkpoint>>()
    val weatherByActivity = mutableMapOf<Long, Weather>()
    var throwOnObserve: Throwable? = null
    var failAppendTimes = 0
    var failAddPhoto = false

    private var nextId = 1L

    override fun observeActivities(): Flow<List<Activity>> = flow {
        throwOnObserve?.let { throw it }
        emitAll(activities)
    }

    override suspend fun getActivity(id: Long): Activity? =
        activities.value.firstOrNull { it.id == id }

    override suspend fun getTrackPoints(activityId: Long): List<TrackPoint> =
        pointsByActivity[activityId].orEmpty().sortedBy { it.point.recordedAtEpochMillis }

    override suspend fun getSparklinePoints(activityId: Long, maxPoints: Int): List<GeoPoint> {
        val all = getTrackPoints(activityId).map { it.point }
        if (all.size <= maxPoints) return all
        val stride = maxOf(1, all.size / maxPoints)
        return all.filterIndexed { index, _ -> index % stride == 0 }
    }

    override suspend fun getPhotos(activityId: Long): List<ActivityPhoto> =
        photosByActivity[activityId].orEmpty()

    override suspend fun getCheckpoints(activityId: Long): List<Checkpoint> =
        checkpointsByActivity[activityId].orEmpty()

    override suspend fun insertActivity(activity: Activity): Long {
        val id = nextId++
        activities.update { it + activity.copy(id = id) }
        return id
    }

    override suspend fun insertActivityWithPoints(activity: Activity, points: List<TrackPoint>): Long {
        val id = nextId++
        activities.update { it + activity.copy(id = id) }
        pointsByActivity[id] = points.map { it.copy(activityId = id) }.toMutableList()
        return id
    }

    override suspend fun updateActivity(activity: Activity) {
        activities.update { list -> list.map { if (it.id == activity.id) activity else it } }
    }

    override suspend fun appendTrackPoints(points: List<TrackPoint>) {
        if (failAppendTimes > 0) {
            failAppendTimes--
            throw IllegalStateException("simulated append failure")
        }
        points.groupBy { it.activityId }.forEach { (activityId, batch) ->
            pointsByActivity.getOrPut(activityId) { mutableListOf() }.addAll(batch)
        }
    }

    override suspend fun addPhoto(photo: ActivityPhoto): Long {
        if (failAddPhoto) throw IllegalStateException("simulated photo failure")
        val id = nextId++
        photosByActivity.getOrPut(photo.activityId) { mutableListOf() }.add(photo.copy(id = id))
        return id
    }

    override suspend fun addCheckpoint(checkpoint: Checkpoint): Long {
        val id = nextId++
        checkpointsByActivity.getOrPut(checkpoint.activityId) { mutableListOf() }
            .add(checkpoint.copy(id = id))
        return id
    }

    override suspend fun deleteActivity(id: Long) {
        activities.update { list -> list.filter { it.id != id } }
        pointsByActivity.remove(id)
        photosByActivity.remove(id)
        checkpointsByActivity.remove(id)
        weatherByActivity.remove(id)
    }

    override suspend fun countActivities(): Int = activities.value.size

    override suspend fun getWeather(activityId: Long): Weather? = weatherByActivity[activityId]

    override suspend fun saveWeather(weather: Weather) {
        weatherByActivity[weather.activityId] = weather
    }
}

class FakeSettingsRepository(
    initial: AppSettings = AppSettings()
) : SettingsRepository {
    val settingsFlow = MutableStateFlow(initial)
    override val settings: Flow<AppSettings> = settingsFlow

    override suspend fun setThemeMode(mode: ThemeMode) =
        settingsFlow.update { it.copy(themeMode = mode) }

    override suspend fun setDynamicColor(enabled: Boolean) =
        settingsFlow.update { it.copy(dynamicColor = enabled) }

    override suspend fun setUnits(units: DistanceUnits) =
        settingsFlow.update { it.copy(units = units) }

    override suspend fun setSimulatorEnabled(enabled: Boolean) =
        settingsFlow.update { it.copy(simulatorEnabled = enabled) }

    override suspend fun setBiometricLockEnabled(enabled: Boolean) =
        settingsFlow.update { it.copy(biometricLockEnabled = enabled) }

    override suspend fun setSamplesSeeded(seeded: Boolean) =
        settingsFlow.update { it.copy(samplesSeeded = seeded) }
}

class FakeLocationProvider : LocationProvider {
    val updates = MutableSharedFlow<GeoPoint>(extraBufferCapacity = 128)
    var current: GeoPoint? = GeoPoint(40.0150, -105.2700, 1620.0, 10f, 0L)
    var updatesError: Throwable? = null

    override fun locationUpdates(): Flow<GeoPoint> = flow {
        updatesError?.let { throw it }
        emitAll(updates)
    }

    override suspend fun currentLocation(): GeoPoint? = current
}

class FakeSyncScheduler : SyncScheduler {
    val processingIds = mutableListOf<Long>()
    var periodicCalls = 0

    override fun enqueueActivityProcessing(activityId: Long) {
        processingIds.add(activityId)
    }

    override fun enqueuePeriodicSync() {
        periodicCalls++
    }
}

class FakeHealthPort : com.traillog.core.domain.repository.HealthPort {
    var available = true
    var granted = true
    val writtenIds = mutableListOf<Long>()
    val deletedIds = mutableListOf<Long>()

    override suspend fun isAvailable(): Boolean = available

    override suspend fun hasWorkoutPermissions(): Boolean = granted

    override suspend fun writeWorkout(activity: Activity): Boolean {
        writtenIds.add(activity.id)
        return granted
    }

    override suspend fun deleteWorkout(activityId: Long): Boolean {
        deletedIds.add(activityId)
        return true
    }

    override suspend fun todaySteps(): Long? = null
}

class FakeWeatherRepository : WeatherRepository {
    var result: Result<Weather> = Result.success(
        Weather(activityId = 0, temperatureCelsius = 20.0, fetchedAtEpochMillis = 0L)
    )
    var calls = 0

    override suspend fun weatherFor(activity: Activity, start: GeoPoint): Result<Weather> {
        calls++
        return result
    }
}
