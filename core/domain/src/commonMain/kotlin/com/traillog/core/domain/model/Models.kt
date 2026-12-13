package com.traillog.core.domain.model

/**
 * Domain models for TrailLog.
 *
 * Timestamps are epoch milliseconds ([Long]) so the domain stays free of
 * platform date APIs and can be shared as Kotlin Multiplatform common code.
 * Presentation code converts to platform date types when formatting.
 */

enum class ActivityType(val label: String) {
    HIKE("Hike"),
    RUN("Run"),
    RIDE("Ride"),
    WALK("Walk")
}

enum class ActivityStatus {
    IN_PROGRESS,
    COMPLETED
}

data class GeoPoint(
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double? = null,
    val accuracyMeters: Float? = null,
    val recordedAtEpochMillis: Long
)

data class Activity(
    val id: Long = 0,
    val type: ActivityType,
    val title: String,
    val startEpochMillis: Long,
    val endEpochMillis: Long? = null,
    val distanceMeters: Double = 0.0,
    val elevationGainMeters: Double = 0.0,
    /** Pause-excluded elapsed seconds, persisted at finish. Zero while recording. */
    val elapsedSeconds: Long = 0,
    val placeName: String? = null,
    val status: ActivityStatus = ActivityStatus.IN_PROGRESS
)

data class TrackPoint(
    val activityId: Long,
    val point: GeoPoint,
    val distanceFromStartMeters: Double,
    val pressureHpa: Double? = null,
    val stepsFromStart: Long? = null,
    val id: Long = 0
)

data class ActivityPhoto(
    val activityId: Long,
    val filePath: String,
    val capturedAtEpochMillis: Long,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val id: Long = 0
)

data class Checkpoint(
    val activityId: Long,
    val name: String,
    val capturedAtEpochMillis: Long,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val id: Long = 0
)

data class Weather(
    val activityId: Long,
    val temperatureCelsius: Double? = null,
    val windSpeedKmh: Double? = null,
    val precipitationMm: Double? = null,
    val weatherCode: Int? = null,
    val summary: String? = null,
    val fetchedAtEpochMillis: Long
)
