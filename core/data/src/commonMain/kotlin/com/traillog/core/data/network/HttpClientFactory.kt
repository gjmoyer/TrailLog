package com.traillog.core.data.network

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/** Platform engine for Ktor. Android uses OkHttp, other targets use theirs. */
expect fun ktorEngine(): HttpClientEngine

fun trailLogHttpClient(block: HttpClientConfig<*>.() -> Unit = {}): HttpClient =
    HttpClient(ktorEngine()) {
        // Error statuses must become exceptions, never empty DTOs.
        expectSuccess = true
        install(ContentNegotiation) {
            json(
                Json {
                    ignoreUnknownKeys = true
                    isLenient = true
                }
            )
        }
        install(HttpTimeout) {
            requestTimeoutMillis = 15_000
            connectTimeoutMillis = 10_000
            socketTimeoutMillis = 15_000
        }
        install(HttpRequestRetry) {
            maxRetries = 2
            retryOnExceptionOrServerErrors(maxRetries = 2)
        }
        defaultRequest {
            // Nominatim requires a descriptive User-Agent with contact info.
            header("User-Agent", "TrailLog/1.0 (Android showcase; github.com/greg/traillog)")
            header("Accept", "application/json")
        }
        block()
    }
