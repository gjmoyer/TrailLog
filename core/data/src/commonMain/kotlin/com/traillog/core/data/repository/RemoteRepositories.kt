package com.traillog.core.data.repository

import com.traillog.core.data.network.NominatimService
import com.traillog.core.data.network.OpenMeteoService
import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.GeoPoint
import com.traillog.core.domain.model.Weather
import com.traillog.core.domain.repository.ActivityRepository
import com.traillog.core.domain.repository.PlaceRepository
import com.traillog.core.domain.repository.WeatherRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToLong
import kotlin.time.Clock

private const val WEATHER_CACHE_TTL_MILLIS = 24L * 60 * 60 * 1000
private const val PLACE_CACHE_TTL_MILLIS = 7L * 24 * 60 * 60 * 1000
private const val NOMINATIM_MIN_INTERVAL_MILLIS = 1_100L

/**
 * Weather with a database cache routed through [ActivityRepository] so it
 * can be faked in tests. Returns stale cache on network failure, but never
 * after cancellation.
 */
class WeatherRepositoryImpl(
    private val activityRepository: ActivityRepository,
    private val openMeteo: OpenMeteoService
) : WeatherRepository {

    override suspend fun weatherFor(activity: Activity, start: GeoPoint): Result<Weather> {
        val now = Clock.System.now().toEpochMilliseconds()
        val cached = activityRepository.getWeather(activity.id)
        if (cached != null && now - cached.fetchedAtEpochMillis < WEATHER_CACHE_TTL_MILLIS) {
            return Result.success(cached)
        }

        return openMeteo
            .weatherAt(start.latitude, start.longitude, activity.startEpochMillis, now)
            .map { raw ->
                Weather(
                    activityId = activity.id,
                    temperatureCelsius = raw.temperatureCelsius,
                    windSpeedKmh = raw.windSpeedKmh,
                    precipitationMm = raw.precipitationMm,
                    weatherCode = raw.weatherCode,
                    summary = raw.summary,
                    fetchedAtEpochMillis = now
                )
            }
            .onSuccess { weather -> activityRepository.saveWeather(weather) }
            .recover { error ->
                if (error is CancellationException) throw error
                cached ?: throw error
            }
    }
}

/**
 * Reverse geocoding with an in-memory cache keyed by rounded coordinates
 * and a minimum interval between calls, as the Nominatim usage policy
 * requires caching and at most one request per second.
 */
class PlaceRepositoryImpl(
    private val nominatim: NominatimService
) : PlaceRepository {

    private val mutex = Mutex()
    private val cache = mutableMapOf<String, Pair<String?, Long>>()
    private var lastCallMillis = 0L

    override suspend fun placeNameFor(point: GeoPoint): Result<String?> {
        val key = "${(point.latitude * 100).roundToLong()}:${(point.longitude * 100).roundToLong()}"
        return mutex.withLock {
            val now = Clock.System.now().toEpochMilliseconds()
            val cached = cache[key]
            if (cached != null && now - cached.second < PLACE_CACHE_TTL_MILLIS) {
                return@withLock Result.success(cached.first)
            }
            val elapsed = now - lastCallMillis
            if (lastCallMillis > 0L && elapsed < NOMINATIM_MIN_INTERVAL_MILLIS) {
                delay(NOMINATIM_MIN_INTERVAL_MILLIS - elapsed)
            }
            lastCallMillis = Clock.System.now().toEpochMilliseconds()
            val result = nominatim.placeNameAt(point.latitude, point.longitude)
            if (result.isSuccess) {
                cache[key] = result.getOrThrow() to Clock.System.now().toEpochMilliseconds()
            }
            result
        }
    }
}
