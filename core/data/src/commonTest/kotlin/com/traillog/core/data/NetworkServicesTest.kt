package com.traillog.core.data

import com.traillog.core.data.network.NominatimService
import com.traillog.core.data.network.OpenMeteoService
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NetworkServicesTest {

    private fun client(
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> io.ktor.client.request.HttpResponseData
    ): HttpClient = HttpClient(MockEngine(handler)) {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
    }

    private fun MockRequestHandleScope.jsonResponse(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK
    ) =
        respond(
            content = body,
            status = status,
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        )

    // 2026-06-15T11:20:00Z in epoch millis (LocalDateTime 11:20 at UTC).
    private val at1120 = kotlin.time.Instant.parse("2026-06-15T11:20:00Z").toEpochMilliseconds()

    @Test
    fun weatherUsesNearestHourFromForecast() = runTest {
        var requestedUrl: String? = null
        val body = """
            {"hourly":{
              "time":["2026-06-15T10:00","2026-06-15T11:00","2026-06-15T12:00"],
              "temperature_2m":[10.0,20.0,30.0],
              "weather_code":[61,0,71],
              "wind_speed_10m":[5.0,7.5,9.0],
              "precipitation":[1.2,0.0,0.4]
            }}
        """.trimIndent()
        val service = OpenMeteoService(client { request ->
            requestedUrl = request.url.toString()
            jsonResponse(body)
        })

        val result = service.weatherAt(
            latitude = 40.0,
            longitude = -105.0,
            atEpochMillis = at1120,
            nowEpochMillis = at1120 + 60_000
        )

        assertTrue(result.isSuccess, "expected success, got $result")
        val weather = result.getOrThrow()
        assertEquals(20.0, weather.temperatureCelsius)
        assertEquals(7.5, weather.windSpeedKmh)
        assertEquals(0.0, weather.precipitationMm)
        assertEquals("Clear sky", weather.summary)
        val url = requestedUrl.orEmpty()
        assertTrue(url.contains("/v1/forecast"), url)
        assertTrue(url.contains("past_days=6"), url)
        assertTrue(url.contains("hourly=temperature_2m"), url)
    }

    @Test
    fun weatherFailureIsResultFailureNotThrow() = runTest {
        val service = OpenMeteoService(client { request ->
            jsonResponse("""{"error":true,"reason":"bad request"}""", HttpStatusCode.BadRequest)
        })
        // No expectSuccess on this test client, so the error body fails
        // decoding into OpenMeteoResponse and must become Result.failure.
        val result = service.weatherAt(40.0, -105.0, at1120, at1120)
        assertTrue(result.isFailure, "expected failure, got $result")
    }

    @Test
    fun describeCodeCoversKnownCodes() {
        assertEquals("Clear sky", OpenMeteoService.describeCode(0))
        assertEquals("Partly cloudy", OpenMeteoService.describeCode(2))
        assertEquals("Foggy", OpenMeteoService.describeCode(48))
        assertEquals("Rain", OpenMeteoService.describeCode(65))
        assertEquals("Snow", OpenMeteoService.describeCode(86))
        assertEquals("Thunderstorm", OpenMeteoService.describeCode(95))
        assertEquals("Unknown conditions", OpenMeteoService.describeCode(null))
        assertEquals("Unknown conditions", OpenMeteoService.describeCode(999))
    }

    @Test
    fun nominatimPrefersCityAndUsesLatLonParams() = runTest {
        var requestedUrl: String? = null
        val service = NominatimService(client { request ->
            requestedUrl = request.url.toString()
            jsonResponse(
                """{"display_name":"Boulder, Colorado, United States",""" +
                    """"address":{"city":"Boulder","state":"Colorado"}}"""
            )
        })

        val result = service.placeNameAt(40.015, -105.27)

        assertEquals("Boulder", result.getOrThrow())
        val url = requestedUrl.orEmpty()
        assertTrue(url.contains("lat=40.015"), url)
        assertTrue(url.contains("lon=-105.27"), url)
        assertTrue(url.contains("format=jsonv2"), url)
    }

    @Test
    fun nominatimFallsBackToDisplayName() = runTest {
        val service = NominatimService(client {
            jsonResponse("""{"display_name":"Boulder, Colorado, United States"}""")
        })
        assertEquals("Boulder", service.placeNameAt(40.015, -105.27).getOrThrow())
    }

    @Test
    fun nominatimTownFallbackWhenNoCity() = runTest {
        val service = NominatimService(client {
            jsonResponse("""{"address":{"town":"Nederland","county":"Boulder County"}}""")
        })
        assertEquals("Nederland", service.placeNameAt(40.015, -105.27).getOrThrow())
    }
}
