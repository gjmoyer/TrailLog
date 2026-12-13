package com.traillog.core.data.repository

import app.cash.sqldelight.Query
import com.traillog.core.data.db.TrailLog
import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.ActivityPhoto
import com.traillog.core.domain.model.Checkpoint
import com.traillog.core.domain.model.TrackPoint
import com.traillog.core.domain.model.Weather
import com.traillog.core.domain.repository.ActivityRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/**
 * SQLDelight backed repository. All blocking database work is confined to
 * the injected dispatcher, inserts read their row id inside the same
 * transaction, and deletes remove child rows explicitly.
 */
class ActivityRepositoryImpl(
    private val database: TrailLog,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ActivityRepository {

    private val queries get() = database.trailLogQueries

    /**
     * Reactive query built on SQLDelight's common [Query.Listener] API, so
     * it works in common code without JVM-only coroutines extensions.
     */
    override fun observeActivities(): Flow<List<Activity>> = callbackFlow {
        val query = queries.selectAllActivities()
        val listener = object : Query.Listener {
            override fun queryResultsChanged() {
                try {
                    trySend(query.executeAsList().map { it.toDomain() })
                } catch (error: Exception) {
                    close(error)
                }
            }
        }
        query.addListener(listener)
        try {
            trySend(query.executeAsList().map { it.toDomain() })
        } catch (error: Exception) {
            close(error)
        }
        awaitClose { query.removeListener(listener) }
    }.conflate().flowOn(ioDispatcher)

    override suspend fun getActivity(id: Long): Activity? = withContext(ioDispatcher) {
        queries.selectActivity(id).executeAsOneOrNull()?.toDomain()
    }

    override suspend fun getTrackPoints(activityId: Long): List<TrackPoint> =
        withContext(ioDispatcher) {
            queries.selectTrackPoints(activityId).executeAsList().map { it.toDomain() }
        }

    override suspend fun getSparklinePoints(
        activityId: Long,
        maxPoints: Int
    ): List<com.traillog.core.domain.model.GeoPoint> = withContext(ioDispatcher) {
        val count = queries.countTrackPointsForActivity(activityId).executeAsOne()
        if (count <= maxPoints) {
            return@withContext queries.selectTrackPoints(activityId).executeAsList()
                .map { it.toDomain().point }
        }
        val stride = maxOf(1L, count / maxPoints)
        val sampled = queries.selectSampledTrackPoints(activityId, stride).executeAsList()
            .map { it.toDomain().point }
        if (sampled.size >= 2) sampled
        else queries.selectTrackPoints(activityId).executeAsList().map { it.toDomain().point }
    }

    override suspend fun getPhotos(activityId: Long): List<ActivityPhoto> =
        withContext(ioDispatcher) {
            queries.selectPhotos(activityId).executeAsList().map { it.toDomain() }
        }

    override suspend fun getCheckpoints(activityId: Long): List<Checkpoint> =
        withContext(ioDispatcher) {
            queries.selectCheckpoints(activityId).executeAsList().map { it.toDomain() }
        }

    override suspend fun insertActivity(activity: Activity): Long =
        withContext(ioDispatcher) {
            var newId = -1L
            database.transaction {
                queries.insertActivity(
                    type = activity.type.name,
                    title = activity.title,
                    start_epoch_ms = activity.startEpochMillis,
                    end_epoch_ms = activity.endEpochMillis,
                    distance_m = activity.distanceMeters,
                    elevation_gain_m = activity.elevationGainMeters,
                    elapsed_seconds = activity.elapsedSeconds,
                    place_name = activity.placeName,
                    status = activity.status.name
                )
                newId = queries.lastInsertRowId().executeAsOne()
            }
            newId
        }

    override suspend fun updateActivity(activity: Activity) {
        withContext(ioDispatcher) {
            queries.updateActivity(
                title = activity.title,
                type = activity.type.name,
                end_epoch_ms = activity.endEpochMillis,
                distance_m = activity.distanceMeters,
                elevation_gain_m = activity.elevationGainMeters,
                elapsed_seconds = activity.elapsedSeconds,
                place_name = activity.placeName,
                status = activity.status.name,
                id = activity.id
            )
        }
    }

    override suspend fun insertActivityWithPoints(
        activity: Activity,
        points: List<TrackPoint>
    ): Long = withContext(ioDispatcher) {
        var newId = -1L
        database.transaction {
            queries.insertActivity(
                type = activity.type.name,
                title = activity.title,
                start_epoch_ms = activity.startEpochMillis,
                end_epoch_ms = activity.endEpochMillis,
                distance_m = activity.distanceMeters,
                elevation_gain_m = activity.elevationGainMeters,
                elapsed_seconds = activity.elapsedSeconds,
                place_name = activity.placeName,
                status = activity.status.name
            )
            newId = queries.lastInsertRowId().executeAsOne()
            points.forEach { trackPoint ->
                queries.insertTrackPoint(
                    activity_id = newId,
                    lat = trackPoint.point.latitude,
                    lng = trackPoint.point.longitude,
                    altitude_m = trackPoint.point.altitudeMeters,
                    accuracy_m = trackPoint.point.accuracyMeters?.toDouble(),
                    recorded_epoch_ms = trackPoint.point.recordedAtEpochMillis,
                    distance_from_start_m = trackPoint.distanceFromStartMeters,
                    pressure_hpa = trackPoint.pressureHpa,
                    steps_from_start = trackPoint.stepsFromStart
                )
            }
        }
        newId
    }

    override suspend fun appendTrackPoints(points: List<TrackPoint>) {
        withContext(ioDispatcher) {
            database.transaction {
                points.forEach { trackPoint ->
                    queries.insertTrackPoint(
                        activity_id = trackPoint.activityId,
                        lat = trackPoint.point.latitude,
                        lng = trackPoint.point.longitude,
                        altitude_m = trackPoint.point.altitudeMeters,
                        accuracy_m = trackPoint.point.accuracyMeters?.toDouble(),
                        recorded_epoch_ms = trackPoint.point.recordedAtEpochMillis,
                        distance_from_start_m = trackPoint.distanceFromStartMeters,
                        pressure_hpa = trackPoint.pressureHpa,
                        steps_from_start = trackPoint.stepsFromStart
                    )
                }
            }
        }
    }

    override suspend fun addPhoto(photo: ActivityPhoto): Long = withContext(ioDispatcher) {
        var newId = -1L
        database.transaction {
            queries.insertPhoto(
                activity_id = photo.activityId,
                file_path = photo.filePath,
                captured_epoch_ms = photo.capturedAtEpochMillis,
                lat = photo.latitude,
                lng = photo.longitude
            )
            newId = queries.lastInsertRowId().executeAsOne()
        }
        newId
    }

    override suspend fun addCheckpoint(checkpoint: Checkpoint): Long =
        withContext(ioDispatcher) {
            var newId = -1L
            database.transaction {
                queries.insertCheckpoint(
                    activity_id = checkpoint.activityId,
                    name = checkpoint.name,
                    captured_epoch_ms = checkpoint.capturedAtEpochMillis,
                    lat = checkpoint.latitude,
                    lng = checkpoint.longitude
                )
                newId = queries.lastInsertRowId().executeAsOne()
            }
            newId
        }

    override suspend fun deleteActivity(id: Long) {
        withContext(ioDispatcher) {
            database.transaction {
                queries.deleteWeatherForActivity(id)
                queries.deleteCheckpointsForActivity(id)
                queries.deletePhotosForActivity(id)
                queries.deleteTrackPointsForActivity(id)
                queries.deleteActivity(id)
            }
        }
    }

    override suspend fun countActivities(): Int = withContext(ioDispatcher) {
        queries.countActivities().executeAsOne().toInt()
    }

    override suspend fun getWeather(activityId: Long): Weather? =
        withContext(ioDispatcher) {
            queries.selectWeather(activityId).executeAsOneOrNull()?.toDomain()
        }

    override suspend fun saveWeather(weather: Weather) {
        withContext(ioDispatcher) {
            queries.insertOrReplaceWeather(
                activity_id = weather.activityId,
                temperature_c = weather.temperatureCelsius,
                wind_kmh = weather.windSpeedKmh,
                precipitation_mm = weather.precipitationMm,
                weather_code = weather.weatherCode?.toLong(),
                summary = weather.summary,
                fetched_epoch_ms = weather.fetchedAtEpochMillis
            )
        }
    }
}
