package com.traillog.core.domain.format

import com.traillog.core.domain.settings.DistanceUnits
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Locale-invariant fixed decimal formatting for common code. Avoids
 * String.format so output is identical on every platform and locale,
 * which matters for GPX coordinates as well as display text.
 */
internal fun formatFixed(value: Double, decimals: Int): String {
    var factor = 1L
    repeat(decimals) { factor *= 10L }
    val scaled = (value * factor.toDouble()).roundToLong()
    val sign = if (scaled < 0L) "-" else ""
    val absolute = abs(scaled)
    val intPart = absolute / factor
    val fraction = (absolute % factor).toString().padStart(decimals, '0')
    return if (decimals == 0) "$sign$intPart" else "$sign$intPart.$fraction"
}

/** Unit-aware formatting for distances, elevation, pace, and durations. */
object Formatters {

    private const val METERS_PER_MILE = 1609.344
    private const val KMH_PER_MPH = 1.609344

    fun formatDistance(meters: Double, units: DistanceUnits): String = when (units) {
        DistanceUnits.METRIC ->
            if (meters < 1000.0) "${meters.roundToInt()} m"
            else "${formatFixed(meters / 1000.0, 2)} km"

        DistanceUnits.IMPERIAL ->
            if (meters < 1609.344) "${(meters * 3.28084).roundToInt()} ft"
            else "${formatFixed(meters / METERS_PER_MILE, 2)} mi"
    }

    fun formatElevation(meters: Double, units: DistanceUnits): String = when (units) {
        DistanceUnits.METRIC -> "${meters.roundToInt()} m"
        DistanceUnits.IMPERIAL -> "${(meters * 3.28084).roundToInt()} ft"
    }

    fun formatSpeed(kmh: Double, units: DistanceUnits): String = when (units) {
        DistanceUnits.METRIC -> "${formatFixed(kmh, 1)} km/h"
        DistanceUnits.IMPERIAL -> "${formatFixed(kmh / KMH_PER_MPH, 1)} mph"
    }

    /** Pace as min:sec per km or per mile. Null input renders as an em dash. */
    fun formatPace(secondsPerKm: Double?, units: DistanceUnits): String {
        if (secondsPerKm == null || secondsPerKm <= 0.0 || secondsPerKm.isNaN()) return "—"
        val perUnit = when (units) {
            DistanceUnits.METRIC -> secondsPerKm
            DistanceUnits.IMPERIAL -> secondsPerKm * KMH_PER_MPH
        }
        val totalSeconds = perUnit.roundToInt()
        val minutes = totalSeconds / 60
        val seconds = (totalSeconds % 60).toString().padStart(2, '0')
        val suffix = when (units) {
            DistanceUnits.METRIC -> "/km"
            DistanceUnits.IMPERIAL -> "/mi"
        }
        return "$minutes:$seconds$suffix"
    }

    fun formatDuration(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600
        val minutes = ((safe % 3600) / 60).toString().padStart(2, '0')
        val seconds = (safe % 60).toString().padStart(2, '0')
        return if (hours > 0) {
            "$hours:$minutes:$seconds"
        } else {
            "${(safe / 60).toString()}:$seconds"
        }
    }
}
