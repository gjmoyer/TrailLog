package com.traillog.recording

import android.content.Context
import android.util.Log
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.ActivityPhoto
import com.traillog.core.domain.model.ActivityStatus
import com.traillog.core.domain.model.ActivityType
import com.traillog.core.domain.model.Checkpoint
import com.traillog.core.domain.model.GeoPoint
import com.traillog.core.domain.model.TrackMath
import com.traillog.core.domain.model.TrackPoint
import com.traillog.core.domain.repository.ActivityRepository
import com.traillog.core.domain.repository.LocationProvider
import com.traillog.core.domain.repository.SettingsRepository
import com.traillog.core.domain.repository.SyncScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

enum class RecordingStatus {
    IDLE,
    RECORDING,
    PAUSED
}

data class RecordingState(
    val status: RecordingStatus = RecordingStatus.IDLE,
    val activityId: Long? = null,
    val activityType: ActivityType = ActivityType.HIKE,
    val points: List<GeoPoint> = emptyList(),
    val distanceMeters: Double = 0.0,
    val elapsedSeconds: Long = 0,
    val altitudeMeters: Double? = null,
    val accuracyMeters: Float? = null,
    val pressureHpa: Double? = null,
    val stepsFromStart: Long? = null,
    val simulatorActive: Boolean = false,
    val startedAtEpochMillis: Long? = null,
    val lastFinishedActivityId: Long? = null,
    val lastFinishedAtMillis: Long = 0L,
    val locationLost: Boolean = false
)

/**
 * Owns the live recording session for the whole process. The foreground
 * service, the Record screen, and photo or checkpoint capture all observe
 * this single state flow, so the session survives navigation.
 *
 * Points are persisted to the repository in small batches while recording,
 * so most of the track survives process death; the tail batch is flushed
 * at finish. Finishing computes final stats and enqueues background
 * processing through the [SyncScheduler] port.
 */
class RecordingManager(
    private val appContext: Context,
    private val locationProvider: LocationProvider,
    private val activityRepository: ActivityRepository,
    private val settingsRepository: SettingsRepository,
    private val syncScheduler: SyncScheduler,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) {

    private val _state = MutableStateFlow(RecordingState())
    val state: StateFlow<RecordingState> = _state.asStateFlow()

    private var locationJob: Job? = null
    private var simulatorJob: Job? = null
    private var tickerJob: Job? = null

    private val pendingPoints = mutableListOf<TrackPoint>()
    private val pointLock = Any()
    private val startMutex = Mutex()
    private val transitionLock = Any()
    private val flushLock = Any()
    private val flushJobs = mutableSetOf<Job>()
    private val sessionPhotoPaths = mutableListOf<String>()

    @Volatile private var finishing = false
    @Volatile private var needsAnchor = true
    @Volatile private var sensorsActive = false
    @Volatile private var segmentStartMillis: Long = 0L
    @Volatile private var accumulatedSeconds: Long = 0L
    private var simulatorEnabled = true
    private var simulatorDistanceMeters = 0.0
    private var simulatorBase: GeoPoint? = null

    private val sensorManager =
        appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    @Volatile private var stepBaseline: Long? = null
    @Volatile private var latestPressureHpa: Double? = null
    @Volatile private var stepsFromStart: Long? = null

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            when (event.sensor.type) {
                Sensor.TYPE_PRESSURE -> {
                    latestPressureHpa = event.values.firstOrNull()?.toDouble()
                    _state.update { it.copy(pressureHpa = latestPressureHpa) }
                }
                Sensor.TYPE_STEP_COUNTER -> {
                    val total = event.values.firstOrNull()?.toLong() ?: return
                    val baseline = stepBaseline
                    if (baseline == null) {
                        stepBaseline = total
                        stepsFromStart = 0L
                    } else {
                        stepsFromStart = total - baseline
                    }
                    _state.update { it.copy(stepsFromStart = stepsFromStart) }
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    suspend fun start(type: ActivityType): Long =
        startMutex.withLock { startLocked(type) }

    private suspend fun startLocked(type: ActivityType): Long {
        val current = _state.value
        if (current.status == RecordingStatus.RECORDING ||
            current.status == RecordingStatus.PAUSED
        ) {
            return current.activityId ?: -1L
        }

        simulatorEnabled = settingsRepository.settings.first().simulatorEnabled
        val now = clockMillis()
        val activity = Activity(
            type = type,
            title = defaultTitle(type, now),
            startEpochMillis = now,
            status = ActivityStatus.IN_PROGRESS
        )
        val id = withContext(Dispatchers.IO) { activityRepository.insertActivity(activity) }

        synchronized(pendingPoints) { pendingPoints.clear() }
        synchronized(sessionPhotoPaths) { sessionPhotoPaths.clear() }
        synchronized(transitionLock) { finishing = false }
        needsAnchor = true
        accumulatedSeconds = 0L
        segmentStartMillis = now
        simulatorDistanceMeters = 0.0
        simulatorBase = null
        stepBaseline = null
        stepsFromStart = null

        _state.value = RecordingState(
            status = RecordingStatus.RECORDING,
            activityId = id,
            activityType = type,
            elapsedSeconds = 0,
            startedAtEpochMillis = now,
            simulatorActive = simulatorEnabled
        )

        registerSensors()
        startTicker()
        startPointCollection()
        // The manager owns the session, so it also owns starting the
        // foreground service. State is already RECORDING, which is what
        // the service reads on creation. Failure leaves the in-process
        // session running instead of silently discarding the start.
        try {
            RecordingService.start(appContext)
        } catch (error: Exception) {
            Log.e(
                "TrailLog",
                "Foreground service could not start; recording continues in-process",
                error
            )
        }
        return id
    }

    fun pause() {
        synchronized(transitionLock) {
            if (finishing) return
            if (_state.value.status != RecordingStatus.RECORDING) return
            val now = clockMillis()
            accumulatedSeconds += ((now - segmentStartMillis) / 1000L).coerceAtLeast(0L)
            segmentStartMillis = now
            _state.update {
                it.copy(status = RecordingStatus.PAUSED, elapsedSeconds = accumulatedSeconds)
            }
        }
        locationJob?.cancel()
        simulatorJob?.cancel()
        locationJob = null
        simulatorJob = null
        unregisterSensors()
        flushPendingPoints()
    }

    fun resume() {
        synchronized(transitionLock) {
            if (finishing) return
            if (_state.value.status != RecordingStatus.PAUSED) return
            segmentStartMillis = clockMillis()
            // Re-anchor on the next fix so the jump across the pause does
            // not become a phantom distance segment.
            needsAnchor = true
            _state.update { it.copy(status = RecordingStatus.RECORDING) }
        }
        registerSensors()
        startPointCollection()
    }

    suspend fun finish(): Long? {
        val activityId: Long
        val activityType: ActivityType
        val finishNow: Long
        synchronized(transitionLock) {
            if (finishing) return null
            val current = _state.value
            activityId = current.activityId ?: return null
            finishing = true
            activityType = current.activityType
            finishNow = clockMillis()
            if (current.status == RecordingStatus.RECORDING) {
                accumulatedSeconds += ((finishNow - segmentStartMillis) / 1000L)
                    .coerceAtLeast(0L)
                segmentStartMillis = finishNow
            }
        }
        try {
            stopSessionJobs()
            flushNow()

            val activity = withContext(Dispatchers.IO) {
                activityRepository.getActivity(activityId)
            }
            if (activity == null) {
                synchronized(transitionLock) { finishing = false }
                _state.value = RecordingState(
                    status = RecordingStatus.IDLE,
                    activityType = activityType
                )
                return null
            }
            val points = withContext(Dispatchers.IO) {
                activityRepository.getTrackPoints(activityId)
            }
            val geoPoints = points.map { it.point }
            val stats = TrackMath.computeStats(geoPoints, activity.startEpochMillis, finishNow)
            withContext(Dispatchers.IO) {
                activityRepository.updateActivity(
                    activity.copy(
                        endEpochMillis = finishNow,
                        distanceMeters = stats.distanceMeters,
                        elevationGainMeters = stats.elevationGainMeters,
                        elapsedSeconds = accumulatedSeconds,
                        status = ActivityStatus.COMPLETED
                    )
                )
            }

            _state.value = RecordingState(
                status = RecordingStatus.IDLE,
                activityType = activityType,
                lastFinishedActivityId = activityId,
                lastFinishedAtMillis = finishNow
            )
            synchronized(transitionLock) { finishing = false }
            syncScheduler.enqueueActivityProcessing(activityId)
            return activityId
        } catch (error: CancellationException) {
            synchronized(transitionLock) { finishing = false }
            throw error
        } catch (error: Exception) {
            Log.e("TrailLog", "Failed to finish recording; session continues", error)
            synchronized(transitionLock) {
                finishing = false
                if (_state.value.status == RecordingStatus.RECORDING) {
                    segmentStartMillis = clockMillis()
                }
            }
            when (_state.value.status) {
                RecordingStatus.RECORDING -> {
                    registerSensors()
                    startTicker()
                    startPointCollection()
                }
                RecordingStatus.PAUSED -> startTicker()
                RecordingStatus.IDLE -> Unit
            }
            return null
        }
    }

    suspend fun discard() {
        val activityId: Long?
        synchronized(transitionLock) {
            if (finishing) return
            finishing = true
            activityId = _state.value.activityId
        }
        try {
            stopSessionJobs()
            val jobs = synchronized(flushLock) { flushJobs.toList() }
            jobs.forEach { it.cancel() }
            jobs.forEach { it.join() }
            synchronized(pendingPoints) { pendingPoints.clear() }
            if (activityId != null) {
                withContext(Dispatchers.IO) { activityRepository.deleteActivity(activityId) }
            }
            deleteSessionPhotoFiles()
            _state.value = RecordingState(
                lastFinishedActivityId = _state.value.lastFinishedActivityId,
                lastFinishedAtMillis = _state.value.lastFinishedAtMillis
            )
        } finally {
            synchronized(transitionLock) { finishing = false }
        }
    }

    private suspend fun deleteSessionPhotoFiles() {
        val paths = synchronized(sessionPhotoPaths) {
            val copy = sessionPhotoPaths.toList()
            sessionPhotoPaths.clear()
            copy
        }
        if (paths.isEmpty()) return
        withContext(Dispatchers.IO) {
            paths.forEach { path -> runCatching { java.io.File(path).delete() } }
        }
    }

    suspend fun addPhoto(filePath: String): Result<Unit> {
        val current = _state.value
        val activityId = current.activityId
            ?: return Result.failure(IllegalStateException("No recording in progress"))
        val point = current.points.lastOrNull()
        return try {
            withContext(Dispatchers.IO) {
                activityRepository.addPhoto(
                    ActivityPhoto(
                        activityId = activityId,
                        filePath = filePath,
                        capturedAtEpochMillis = clockMillis(),
                        latitude = point?.latitude,
                        longitude = point?.longitude
                    )
                )
            }
            synchronized(sessionPhotoPaths) { sessionPhotoPaths.add(filePath) }
            Result.success(Unit)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.e("TrailLog", "Failed to save activity photo", error)
            Result.failure(error)
        }
    }

    suspend fun addCheckpoint(name: String): Result<Unit> {
        val current = _state.value
        val activityId = current.activityId
            ?: return Result.failure(IllegalStateException("No recording in progress"))
        val point = current.points.lastOrNull()
        return try {
            withContext(Dispatchers.IO) {
                activityRepository.addCheckpoint(
                    Checkpoint(
                        activityId = activityId,
                        name = name.take(120),
                        capturedAtEpochMillis = clockMillis(),
                        latitude = point?.latitude,
                        longitude = point?.longitude
                    )
                )
            }
            Result.success(Unit)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.e("TrailLog", "Failed to save checkpoint", error)
            Result.failure(error)
        }
    }

    fun consumeFinishedId(): Long? {
        val id = _state.value.lastFinishedActivityId ?: return null
        _state.update { it.copy(lastFinishedActivityId = null) }
        return id
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                val current = _state.value
                if (current.status != RecordingStatus.IDLE) {
                    val now = clockMillis()
                    val elapsed = if (current.status == RecordingStatus.RECORDING) {
                        accumulatedSeconds +
                            ((now - segmentStartMillis) / 1000L)
                    } else {
                        accumulatedSeconds
                    }
                    // Watchdog: a silent location flow (tunnel, fused
                    // outage) never completes, so derive "lost" from the
                    // age of the newest fix instead of flow completion.
                    var locationLost = current.locationLost
                    if (current.status == RecordingStatus.RECORDING &&
                        !current.simulatorActive
                    ) {
                        val last = current.points.lastOrNull()
                        val startedAt = current.startedAtEpochMillis
                        locationLost = if (last == null) {
                            startedAt != null &&
                                now - startedAt > LOCATION_LOST_INITIAL_DELAY_MILLIS
                        } else {
                            now - last.recordedAtEpochMillis > LOCATION_LOST_STALE_MILLIS
                        }
                    }
                    _state.update {
                        it.copy(
                            elapsedSeconds = elapsed.coerceAtLeast(0L),
                            locationLost = locationLost
                        )
                    }
                }
                delay(1_000L)
            }
        }
    }

    private fun startPointCollection() {
        locationJob?.cancel()
        simulatorJob?.cancel()
        locationJob = null
        simulatorJob = null

        if (!simulatorEnabled) {
            locationJob = scope.launch {
                try {
                    locationProvider.locationUpdates().collect { point ->
                        if (_state.value.status == RecordingStatus.RECORDING) {
                            if (_state.value.locationLost) {
                                _state.update { it.copy(locationLost = false) }
                            }
                            onPoint(point)
                        }
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Log.e("TrailLog", "Location updates failed", error)
                } finally {
                    if (!_state.value.locationLost &&
                        _state.value.status == RecordingStatus.RECORDING &&
                        !simulatorEnabled
                    ) {
                        _state.update { it.copy(locationLost = true) }
                    }
                }
            }
        }

        if (simulatorEnabled) {
            simulatorJob = scope.launch {
                simulatorBase = locationProvider.currentLocation()
                    ?: GeoPoint(40.0150, -105.2700, 1620.0, 10f, clockMillis())
                while (isActive) {
                    if (_state.value.status == RecordingStatus.RECORDING) {
                        onPoint(nextSimulatorPoint())
                    }
                    delay(2_000L)
                }
            }
        }
    }

    private fun onPoint(point: GeoPoint) {
        synchronized(pointLock) { onPointLocked(point) }
    }

    private fun onPointLocked(point: GeoPoint) {
        // A fix racing finish() must not enter memory after the final
        // flush: it would never reach the database.
        if (finishing) return
        val current = _state.value
        val activityId = current.activityId ?: return
        val last = current.points.lastOrNull()

        val accuracy = point.accuracyMeters
        var addedDistance = 0.0
        if (needsAnchor) {
            // First fix of a session (or after resume): wait for a decent
            // accuracy so a wild cold-start fix cannot poison the anchor.
            if (accuracy != null && accuracy > 100f) return
            needsAnchor = false
        } else if (last != null) {
            if (accuracy != null && accuracy > 65f) return
            if (!TrackMath.isPlausibleSegment(last, point)) return
            // Match TrackMath's saved stats: a long outage is a new
            // anchor, not movement, so it adds no live distance either.
            addedDistance = if (TrackMath.isGapSegment(last, point)) {
                0.0
            } else {
                TrackMath.haversineMeters(last, point)
            }
        }

        val distanceFromStart = current.distanceMeters + addedDistance
        val trackPoint = TrackPoint(
            activityId = activityId,
            point = point,
            distanceFromStartMeters = distanceFromStart,
            pressureHpa = latestPressureHpa,
            stepsFromStart = stepsFromStart
        )
        val pendingCount = synchronized(pendingPoints) {
            pendingPoints.add(trackPoint)
            pendingPoints.size
        }
        if (pendingCount >= 8) flushPendingPoints()

        _state.update {
            it.copy(
                points = it.points + point,
                distanceMeters = distanceFromStart,
                altitudeMeters = point.altitudeMeters,
                accuracyMeters = point.accuracyMeters
            )
        }
    }

    private fun nextSimulatorPoint(): GeoPoint {
        val base = simulatorBase ?: GeoPoint(
            40.0150, -105.2700, 1620.0, 10f, clockMillis()
        )
        val speed = when (_state.value.activityType) {
            ActivityType.RIDE -> 8.0
            ActivityType.RUN -> 3.2
            ActivityType.WALK -> 1.5
            ActivityType.HIKE -> 1.7
        }
        simulatorDistanceMeters += speed * 2.0
        val route = SIMULATOR_ROUTE_METERS
        val totalLength = route.zipWithNext { a, b ->
            sqrt((b.first - a.first) * (b.first - a.first) + (b.second - a.second) * (b.second - a.second))
        }.sum()
        var remaining = simulatorDistanceMeters % totalLength
        var x = route.first().first
        var y = route.first().second
        for (index in 1 until route.size) {
            val from = route[index - 1]
            val to = route[index]
            val segment = sqrt(
                (to.first - from.first) * (to.first - from.first) +
                    (to.second - from.second) * (to.second - from.second)
            )
            if (remaining <= segment) {
                val fraction = if (segment > 0) remaining / segment else 0.0
                x = from.first + (to.first - from.first) * fraction
                y = from.second + (to.second - from.second) * fraction
                break
            }
            remaining -= segment
            x = to.first
            y = to.second
        }
        val baseAltitude = base.altitudeMeters ?: 1620.0
        val latitude = base.latitude + y / 111_320.0
        val longitude = base.longitude +
            x / (111_320.0 * cos(Math.toRadians(base.latitude)))
        return GeoPoint(
            latitude = latitude,
            longitude = longitude,
            altitudeMeters = baseAltitude + sin(simulatorDistanceMeters / 150.0) * 14.0,
            accuracyMeters = 8f,
            recordedAtEpochMillis = clockMillis()
        )
    }

    /**
     * Writes a snapshot of the pending prefix. Points leave the queue only
     * after a successful insert, so a failed flush is retried by the next
     * flush instead of silently losing the batch. Only one flush runs at
     * a time so snapshots cannot overlap and double-insert.
     */
    private fun flushPendingPoints() {
        val batch = synchronized(pendingPoints) { pendingPoints.toList() }
        if (batch.isEmpty()) return
        val job = synchronized(flushLock) {
            if (flushJobs.isNotEmpty()) return
            val launched = scope.launch {
                try {
                    activityRepository.appendTrackPoints(batch)
                    removeFlushedPrefix(batch.size)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Log.e(
                        "TrailLog",
                        "Failed to flush ${batch.size} track points; will retry",
                        error
                    )
                }
            }
            flushJobs.add(launched)
            launched
        } ?: return
        job.invokeOnCompletion {
            synchronized(flushLock) { flushJobs.remove(job) }
        }
    }

    /** Joins any in-flight flush, then writes the tail batch. */
    private suspend fun flushNow() {
        while (true) {
            val jobs = synchronized(flushLock) { flushJobs.toList() }
            if (jobs.isEmpty()) break
            jobs.forEach { it.join() }
        }
        val batch = synchronized(pendingPoints) { pendingPoints.toList() }
        if (batch.isEmpty()) return
        try {
            withContext(Dispatchers.IO) { activityRepository.appendTrackPoints(batch) }
            removeFlushedPrefix(batch.size)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.e(
                "TrailLog",
                "Final track-point flush failed; ${batch.size} points kept in memory",
                error
            )
        }
    }

    private fun removeFlushedPrefix(count: Int) {
        synchronized(pendingPoints) {
            val removable = count.coerceAtMost(pendingPoints.size)
            if (removable > 0) {
                pendingPoints.subList(0, removable).clear()
            }
        }
    }

    private fun stopSessionJobs() {
        locationJob?.cancel()
        simulatorJob?.cancel()
        tickerJob?.cancel()
        locationJob = null
        simulatorJob = null
        tickerJob = null
        unregisterSensors()
    }

    private fun registerSensors() {
        if (sensorsActive) return
        val manager = sensorManager ?: return
        manager.getDefaultSensor(Sensor.TYPE_PRESSURE)?.let { sensor ->
            manager.registerListener(sensorListener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        }
        manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)?.let { sensor ->
            manager.registerListener(sensorListener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        }
        sensorsActive = true
    }

    private fun unregisterSensors() {
        sensorManager?.unregisterListener(sensorListener)
        sensorsActive = false
    }

    private fun defaultTitle(type: ActivityType, nowEpochMillis: Long): String {
        val format = java.text.SimpleDateFormat("MMM d, HH:mm", java.util.Locale.US)
        return "${type.label} ${format.format(java.util.Date(nowEpochMillis))}"
    }

    private companion object {
        /** No first fix within this window after start counts as lost. */
        private const val LOCATION_LOST_INITIAL_DELAY_MILLIS = 15_000L

        /** Newest fix older than this while recording counts as lost. */
        private const val LOCATION_LOST_STALE_MILLIS = 30_000L

        /** Closed demo loop in metres east and north of the start point. */
        val SIMULATOR_ROUTE_METERS = listOf(
            0.0 to 0.0,
            300.0 to 80.0,
            520.0 to 240.0,
            430.0 to 430.0,
            180.0 to 520.0,
            -80.0 to 350.0,
            -160.0 to 140.0,
            0.0 to 0.0
        )
    }
}
