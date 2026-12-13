package com.traillog.core.data.network

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class NominatimResponse(
    @SerialName("display_name") val displayName: String? = null,
    val address: Address? = null
) {
    @Serializable
    data class Address(
        val city: String? = null,
        val town: String? = null,
        val village: String? = null,
        val hamlet: String? = null,
        val county: String? = null,
        val state: String? = null
    )
}

/** Reverse geocoding via Nominatim. Parameters are named lat and lon. */
class NominatimService(private val httpClient: HttpClient) {

    suspend fun placeNameAt(latitude: Double, longitude: Double): Result<String?> {
        return try {
            val response: NominatimResponse = httpClient.get(REVERSE_URL) {
                parameter("format", "jsonv2")
                parameter("lat", latitude)
                parameter("lon", longitude)
                parameter("zoom", 10)
                parameter("addressdetails", 1)
            }.body()
            val address = response.address
            Result.success(
                address?.city
                    ?: address?.town
                    ?: address?.village
                    ?: address?.hamlet
                    ?: address?.county
                    ?: response.displayName?.substringBefore(",")
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    private companion object {
        const val REVERSE_URL = "https://nominatim.openstreetmap.org/reverse"
    }
}
