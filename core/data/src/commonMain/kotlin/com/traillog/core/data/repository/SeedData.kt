package com.traillog.core.data.repository

import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.ActivityStatus
import com.traillog.core.domain.model.ActivityType
import com.traillog.core.domain.model.Checkpoint
import com.traillog.core.domain.model.GeoPoint
import com.traillog.core.domain.model.TrackMath
import com.traillog.core.domain.model.TrackPoint
import com.traillog.core.domain.repository.ActivityRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToLong

/**
 * First-run sample activities so the app is useful before the first real
 * recording. Routes are generated from waypoints around Boulder, Colorado.
 */
object SeedData {

    private data class Waypoint(val latitude: Double, val longitude: Double, val altitude: Double)

    private const val DAY_MILLIS = 24L * 60 * 60 * 1000

    private val seedMutex = Mutex()

    suspend fun seedIfEmpty(repository: ActivityRepository, nowEpochMillis: Long) {
        seedMutex.withLock { seedLocked(repository, nowEpochMillis) }
    }

    private suspend fun seedLocked(repository: ActivityRepository, nowEpochMillis: Long) {
        // Callers gate on the persisted samplesSeeded flag so deleting all
        // activities does not resurrect the samples. Dedupe by title here
        // so a process death mid-seed can safely resume.

        insertSample(
            repository = repository,
            activity = Activity(
                type = ActivityType.HIKE,
                title = "Flatirons Vista Loop",
                startEpochMillis = nowEpochMillis - 2 * DAY_MILLIS,
                placeName = "Boulder",
                status = ActivityStatus.COMPLETED
            ),
            waypoints = listOf(
                Waypoint(40.0150, -105.2700, 1620.0),
                Waypoint(40.0210, -105.2850, 1705.0),
                Waypoint(40.0280, -105.2980, 1830.0),
                Waypoint(40.0330, -105.2880, 1790.0),
                Waypoint(40.0260, -105.2720, 1680.0),
                Waypoint(40.0150, -105.2700, 1620.0)
            ),
            speedMetersPerSecond = 1.6,
            sampleStepMeters = 30.0
        )

        insertSample(
            repository = repository,
            activity = Activity(
                type = ActivityType.RUN,
                title = "Boulder Creek Path Run",
                startEpochMillis = nowEpochMillis - DAY_MILLIS,
                placeName = "Boulder",
                status = ActivityStatus.COMPLETED
            ),
            waypoints = listOf(
                Waypoint(40.0160, -105.2730, 1615.0),
                Waypoint(40.0185, -105.2500, 1605.0),
                Waypoint(40.0200, -105.2250, 1595.0),
                Waypoint(40.0180, -105.2000, 1588.0),
                Waypoint(40.0160, -105.2730, 1615.0)
            ),
            speedMetersPerSecond = 3.1,
            sampleStepMeters = 30.0
        )

        val ride = insertSample(
            repository = repository,
            activity = Activity(
                type = ActivityType.RIDE,
                title = "Lefthand Canyon Ride",
                startEpochMillis = nowEpochMillis - 4 * DAY_MILLIS,
                placeName = "Niwot",
                status = ActivityStatus.COMPLETED
            ),
            waypoints = listOf(
                Waypoint(40.1000, -105.2000, 1560.0),
                Waypoint(40.1180, -105.2600, 1680.0),
                Waypoint(40.1350, -105.3300, 1980.0),
                Waypoint(40.1500, -105.3900, 2250.0),
                Waypoint(40.1420, -105.3200, 2050.0),
                Waypoint(40.1000, -105.2000, 1560.0)
            ),
            speedMetersPerSecond = 7.5,
            sampleStepMeters = 75.0
        )

        repository.addCheckpoint(
            Checkpoint(
                activityId = ride.first,
                name = "Canyon mouth",
                capturedAtEpochMillis = ride.second,
                latitude = 40.1180,
                longitude = -105.2600
            )
        )
    }

    /** Returns the new activity id and an estimated checkpoint timestamp. */
    private suspend fun insertSample(
        repository: ActivityRepository,
        activity: Activity,
        waypoints: List<Waypoint>,
        speedMetersPerSecond: Double,
        sampleStepMeters: Double
    ): Pair<Long, Long> {
        val existingTitles = repository.observeActivities().first().map { it.title }.toSet()
        if (activity.title in existingTitles) {
            return -1L to activity.startEpochMillis
        }
        val sampled = sampleRoute(waypoints, sampleStepMeters)
        val points = mutableListOf<GeoPoint>()
        var elapsedMillis = 0L
        sampled.forEachIndexed { index, waypoint ->
            if (index > 0) {
                val previous = sampled[index - 1]
                val segmentMeters = TrackMath.haversineMeters(
                    GeoPoint(previous.latitude, previous.longitude, recordedAtEpochMillis = 0),
                    GeoPoint(waypoint.latitude, waypoint.longitude, recordedAtEpochMillis = 0)
                )
                elapsedMillis += (segmentMeters / speedMetersPerSecond * 1000).roundToLong()
            }
            points += GeoPoint(
                latitude = waypoint.latitude,
                longitude = waypoint.longitude,
                altitudeMeters = waypoint.altitude,
                accuracyMeters = 5f,
                recordedAtEpochMillis = activity.startEpochMillis + elapsedMillis
            )
        }

        val stats = TrackMath.computeStats(points, activity.startEpochMillis, null)
        val completed = activity.copy(
            endEpochMillis = points.last().recordedAtEpochMillis,
            distanceMeters = stats.distanceMeters,
            elevationGainMeters = stats.elevationGainMeters,
            elapsedSeconds = stats.elapsedSeconds
        )
        var cumulative = 0.0
        val trackPoints = points.mapIndexed { index, point ->
            if (index > 0) {
                cumulative += TrackMath.haversineMeters(points[index - 1], point)
            }
            TrackPoint(
                activityId = 0L,
                point = point,
                distanceFromStartMeters = cumulative
            )
        }
        val id = repository.insertActivityWithPoints(completed, trackPoints)
        return id to activity.startEpochMillis + (elapsedMillis / 3)
    }

    private fun sampleRoute(waypoints: List<Waypoint>, stepMeters: Double): List<Waypoint> {
        val result = mutableListOf(waypoints.first())
        for (index in 1 until waypoints.size) {
            val from = waypoints[index - 1]
            val to = waypoints[index]
            val segmentMeters = TrackMath.haversineMeters(
                GeoPoint(from.latitude, from.longitude, recordedAtEpochMillis = 0),
                GeoPoint(to.latitude, to.longitude, recordedAtEpochMillis = 0)
            )
            val steps = maxOf(1, (segmentMeters / stepMeters).toInt())
            for (step in 1..steps) {
                val fraction = step.toDouble() / steps
                result += Waypoint(
                    latitude = from.latitude + (to.latitude - from.latitude) * fraction,
                    longitude = from.longitude + (to.longitude - from.longitude) * fraction,
                    altitude = from.altitude + (to.altitude - from.altitude) * fraction
                )
            }
        }
        return result
    }
}
