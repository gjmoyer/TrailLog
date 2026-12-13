package com.traillog.recording

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.traillog.core.domain.model.GeoPoint
import com.traillog.core.domain.repository.LocationProvider
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Fused Location updates with a LocationManager GPS fallback in a high
 * priority configuration. Both the fused callback and the fallback listener
 * are removed when the flow collector leaves.
 */
class TrailLocationProvider(
    private val appContext: Context
) : LocationProvider {

    private val fusedClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(appContext)
    private val locationManager =
        appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    override fun locationUpdates(): Flow<GeoPoint> = callbackFlow {
        if (!hasLocationPermission() || !isLocationEnabled()) {
            close()
            return@callbackFlow
        }

        val receivedFusedFix = AtomicBoolean(false)
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { location ->
                    receivedFusedFix.set(true)
                    trySend(location.toGeoPoint())
                }
            }
        }
        var fallbackListener: LocationListener? = null
        var fusedStarted = false

        if (ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            close()
            return@callbackFlow
        }

        try {
            val priority = if (hasFineLocationPermission()) {
                Priority.PRIORITY_HIGH_ACCURACY
            } else {
                Priority.PRIORITY_BALANCED_POWER_ACCURACY
            }
            val request = LocationRequest.Builder(priority, 2_000L)
                .setMinUpdateIntervalMillis(1_000L)
                .build()
            fusedClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
            fusedStarted = true
            // A fused request can succeed yet stay silent (indoors, Play
            // Services friction). Engage the GPS fallback late instead of
            // waiting forever; duplicate fixes are filtered downstream.
            launch {
                delay(FALLBACK_DELAY_MILLIS)
                if (!receivedFusedFix.get() && fallbackListener == null) {
                    fallbackListener = startGpsFallback { point -> trySend(point) }
                }
            }
        } catch (error: Exception) {
            fallbackListener = startGpsFallback { point -> trySend(point) }
        }

        awaitClose {
            if (fusedStarted) {
                fusedClient.removeLocationUpdates(callback)
            }
            fallbackListener?.let { listener ->
                runCatching { locationManager?.removeUpdates(listener) }
            }
        }
    }

    override suspend fun currentLocation(): GeoPoint? {
        if (ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }
        val fused = runCatching {
            withTimeoutOrNull(CURRENT_FIX_TIMEOUT_MILLIS) { awaitLastLocation() }
        }.getOrNull()
        val manager = locationManager
        val gpsKnown = manager?.let { mgr ->
            runCatching { mgr.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull()
        }
        val networkKnown = manager?.let { mgr ->
            runCatching { mgr.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) }.getOrNull()
        }
        val candidates = listOfNotNull(fused, gpsKnown, networkKnown)

        // Fast path: any fresh cached fix.
        candidates.firstOrNull { isFresh(it) }?.let { return it.toGeoPoint() }

        // Active one-shot fix. Cached lastLocation is often null until
        // updates are requested (notably on emulators), and a static
        // emulator fix ages past the freshness window without renewing.
        val active = runCatching {
            withTimeoutOrNull(ACTIVE_FIX_TIMEOUT_MILLIS) { awaitCurrentLocation() }
        }.getOrNull()
        if (active != null) return active.toGeoPoint()

        // Last resort: the newest known fix regardless of age. Returning
        // null here strands the idle map at (0, 0) whenever the newest
        // fix is older than the freshness window, which is exactly the
        // normal state of an idle device nobody is requesting updates from.
        return candidates.maxByOrNull { it.time }?.toGeoPoint()
    }

    private fun isFresh(location: Location): Boolean =
        isFreshFix(location.time, System.currentTimeMillis(), MAX_FIX_AGE_MILLIS)

    private suspend fun awaitCurrentLocation(): Location? {
        if (ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }
        val priority = if (hasFineLocationPermission()) {
            Priority.PRIORITY_HIGH_ACCURACY
        } else {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }
        val tokenSource = CancellationTokenSource()
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { tokenSource.cancel() }
            fusedClient.getCurrentLocation(priority, tokenSource.token)
                .addOnSuccessListener { location ->
                    if (continuation.isActive) continuation.resume(location)
                }
                .addOnFailureListener { error ->
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
        }
    }

    private suspend fun awaitLastLocation(): Location? {
        if (ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }
        return suspendCancellableCoroutine { continuation ->
            fusedClient.lastLocation
                .addOnSuccessListener { location ->
                    if (continuation.isActive) continuation.resume(location)
                }
                .addOnFailureListener { error ->
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
        }
    }

    private fun startGpsFallback(emit: (GeoPoint) -> Unit): LocationListener? {
        if (ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }
        val manager = locationManager ?: return null
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                emit(location.toGeoPoint())
            }

            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

            override fun onProviderEnabled(provider: String) = Unit

            override fun onProviderDisabled(provider: String) = Unit
        }
        return runCatching {
            manager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                2_000L,
                0f,
                listener,
                Looper.getMainLooper()
            )
            listener
        }.getOrNull()
    }

    private fun hasFineLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    private fun hasLocationPermission(): Boolean =
        hasFineLocationPermission() ||
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

    private fun isLocationEnabled(): Boolean {
        val manager = locationManager ?: return true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            manager.isLocationEnabled
        } else {
            @Suppress("DEPRECATION")
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }
    }

    private fun Location.toGeoPoint(): GeoPoint = GeoPoint(
        latitude = latitude,
        longitude = longitude,
        altitudeMeters = if (hasAltitude()) altitude else null,
        accuracyMeters = if (hasAccuracy()) accuracy else null,
        recordedAtEpochMillis = if (time > 0L) time else System.currentTimeMillis()
    )

    private companion object {
        const val CURRENT_FIX_TIMEOUT_MILLIS = 3_000L
        const val ACTIVE_FIX_TIMEOUT_MILLIS = 8_000L
        const val MAX_FIX_AGE_MILLIS = 5 * 60 * 1_000L
        const val FALLBACK_DELAY_MILLIS = 10_000L
    }
}

/** Freshness test for cached fixes. Zero-time fixes are never fresh. */
internal fun isFreshFix(fixTimeMillis: Long, nowMillis: Long, maxAgeMillis: Long): Boolean =
    fixTimeMillis > 0L && nowMillis - fixTimeMillis <= maxAgeMillis
