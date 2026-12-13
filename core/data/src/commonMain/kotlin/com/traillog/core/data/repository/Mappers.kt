package com.traillog.core.data.repository

import com.traillog.core.data.db.Activity as ActivityRow
import com.traillog.core.data.db.Activity_photo as PhotoRow
import com.traillog.core.data.db.Checkpoint as CheckpointRow
import com.traillog.core.data.db.Track_point as TrackPointRow
import com.traillog.core.data.db.Weather_cache as WeatherRow
import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.ActivityPhoto
import com.traillog.core.domain.model.ActivityStatus
import com.traillog.core.domain.model.ActivityType
import com.traillog.core.domain.model.Checkpoint
import com.traillog.core.domain.model.GeoPoint
import com.traillog.core.domain.model.TrackPoint
import com.traillog.core.domain.model.Weather

internal fun ActivityRow.toDomain(): Activity = Activity(
    id = id,
    type = runCatching { ActivityType.valueOf(type) }.getOrDefault(ActivityType.HIKE),
    title = title,
    startEpochMillis = start_epoch_ms,
    endEpochMillis = end_epoch_ms,
    distanceMeters = distance_m,
    elevationGainMeters = elevation_gain_m,
    elapsedSeconds = elapsed_seconds,
    placeName = place_name,
    status = runCatching { ActivityStatus.valueOf(status) }
        .getOrDefault(ActivityStatus.COMPLETED)
)

internal fun TrackPointRow.toDomain(): TrackPoint = TrackPoint(
    activityId = activity_id,
    point = GeoPoint(
        latitude = lat,
        longitude = lng,
        altitudeMeters = altitude_m,
        accuracyMeters = accuracy_m?.toFloat(),
        recordedAtEpochMillis = recorded_epoch_ms
    ),
    distanceFromStartMeters = distance_from_start_m,
    pressureHpa = pressure_hpa,
    stepsFromStart = steps_from_start,
    id = id
)

internal fun PhotoRow.toDomain(): ActivityPhoto = ActivityPhoto(
    activityId = activity_id,
    filePath = file_path,
    capturedAtEpochMillis = captured_epoch_ms,
    latitude = lat,
    longitude = lng,
    id = id
)

internal fun CheckpointRow.toDomain(): Checkpoint = Checkpoint(
    activityId = activity_id,
    name = name,
    capturedAtEpochMillis = captured_epoch_ms,
    latitude = lat,
    longitude = lng,
    id = id
)

internal fun WeatherRow.toDomain(): Weather = Weather(
    activityId = activity_id,
    temperatureCelsius = temperature_c,
    windSpeedKmh = wind_kmh,
    precipitationMm = precipitation_mm,
    weatherCode = weather_code?.toInt(),
    summary = summary,
    fetchedAtEpochMillis = fetched_epoch_ms
)
