package com.traillog.core.data.network

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.time.Instant

data class RawWeather(
    val temperatureCelsius: Double?,
    val windSpeedKmh: Double?,
    val precipitationMm: Double?,
    val weatherCode: Int?,
    val summary: String
)

@Serializable
data class OpenMeteoResponse(
    val hourly: Hourly? = null
) {
    @Serializable
    data class Hourly(
        val time: List<String> = emptyList(),
        @SerialName("temperature_2m") val temperature2m: List<Double?> = emptyList(),
        @SerialName("weather_code") val weatherCode: List<Int?> = emptyList(),
        @SerialName("wind_speed_10m") val windSpeed10m: List<Double?> = emptyList(),
        val precipitation: List<Double?> = emptyList()
    )
}

/**
 * Open-Meteo client (no API key). The hour nearest the activity start is
 * always used, so yesterday's rain is never reported as today's sunshine.
 * Recent activities use the forecast API with past days included. Older
 * activities use the archive API.
 */
class OpenMeteoService(private val httpClient: HttpClient) {

    suspend fun weatherAt(
        latitude: Double,
        longitude: Double,
        atEpochMillis: Long,
        nowEpochMillis: Long
    ): Result<RawWeather> {
        return try {
            val response = if (nowEpochMillis - atEpochMillis < FORECAST_WINDOW_MILLIS) {
                fetchForecast(latitude, longitude)
            } else {
                fetchArchive(latitude, longitude, atEpochMillis)
            }
            Result.success(hourlyNearest(response.hourly, atEpochMillis))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    private suspend fun fetchForecast(latitude: Double, longitude: Double): OpenMeteoResponse {
        return httpClient.get(FORECAST_URL) {
            parameter("latitude", latitude)
            parameter("longitude", longitude)
            parameter("timezone", "UTC")
            parameter("past_days", 6)
            parameter("forecast_days", 1)
            parameter(
                "hourly",
                "temperature_2m,weather_code,wind_speed_10m,precipitation"
            )
        }.body()
    }

    private suspend fun fetchArchive(
        latitude: Double,
        longitude: Double,
        atEpochMillis: Long
    ): OpenMeteoResponse {
        val date = Instant.fromEpochMilliseconds(atEpochMillis).toString().take(10)
        return httpClient.get(ARCHIVE_URL) {
            parameter("latitude", latitude)
            parameter("longitude", longitude)
            parameter("timezone", "UTC")
            parameter("start_date", date)
            parameter("end_date", date)
            parameter(
                "hourly",
                "temperature_2m,weather_code,wind_speed_10m,precipitation"
            )
        }.body()
    }

    private fun hourlyNearest(hourly: OpenMeteoResponse.Hourly?, atEpochMillis: Long): RawWeather {
        require(hourly != null && hourly.time.isNotEmpty()) { "Open-Meteo returned no hourly data" }
        var bestIndex = 0
        var bestDelta = Long.MAX_VALUE
        hourly.time.forEachIndexed { index, timeText ->
            val parsed = runCatching {
                LocalDateTime.parse(timeText).toInstant(TimeZone.UTC).toEpochMilliseconds()
            }.getOrNull() ?: return@forEachIndexed
            val delta = abs(parsed - atEpochMillis)
            if (delta < bestDelta) {
                bestDelta = delta
                bestIndex = index
            }
        }
        val code = hourly.weatherCode.getOrNull(bestIndex)
        return RawWeather(
            temperatureCelsius = hourly.temperature2m.getOrNull(bestIndex),
            windSpeedKmh = hourly.windSpeed10m.getOrNull(bestIndex),
            precipitationMm = hourly.precipitation.getOrNull(bestIndex),
            weatherCode = code,
            summary = describeCode(code)
        )
    }

    companion object {
        private const val FORECAST_URL = "https://api.open-meteo.com/v1/forecast"
        private const val ARCHIVE_URL = "https://archive-api.open-meteo.com/v1/archive"
        private const val FORECAST_WINDOW_MILLIS = 6L * 24 * 60 * 60 * 1000

        fun describeCode(code: Int?): String = when (code) {
            0 -> "Clear sky"
            1, 2, 3 -> "Partly cloudy"
            45, 48 -> "Foggy"
            51, 53, 55, 56, 57 -> "Drizzle"
            61, 63, 65, 66, 67, 80, 81, 82 -> "Rain"
            71, 73, 75, 77, 85, 86 -> "Snow"
            95, 96, 99 -> "Thunderstorm"
            else -> "Unknown conditions"
        }
    }
}
