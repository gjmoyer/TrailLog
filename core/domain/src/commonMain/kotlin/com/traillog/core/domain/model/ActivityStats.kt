package com.traillog.core.domain.model

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.PI
import kotlin.math.sqrt

data class ActivityStats(
    val distanceMeters: Double,
    val elapsedSeconds: Long,
    val elevationGainMeters: Double,
    val elevationLossMeters: Double,
    val pointCount: Int
) {
    /** Average pace in seconds per kilometre, null when not moving yet. */
    val averagePaceSecondsPerKm: Double?
        get() = if (distanceMeters > 50.0 && elapsedSeconds > 0) {
            elapsedSeconds / (distanceMeters / 1000.0)
        } else {
            null
        }

    /** Average speed in km/h over the elapsed time. */
    val averageSpeedKmh: Double
        get() = if (elapsedSeconds > 0) {
            (distanceMeters / 1000.0) / (elapsedSeconds / 3600.0)
        } else {
            0.0
        }
}

/**
 * Pure track math shared by the live recorder and by history rendering.
 * No platform APIs, so it runs identically in common code and unit tests.
 */
object TrackMath {

    private const val EARTH_RADIUS_METERS = 6_371_000.0

    /** Segments implying more than this speed are treated as GPS glitches. */
    private const val MAX_PLAUSIBLE_SPEED_MPS = 45.0

    /**
     * Segments spanning more than this are recording gaps (pause, resume,
     * or lost GPS), not movement. The candidate becomes the new anchor but
     * the segment contributes no distance or elevation change.
     */
    private const val MAX_SEGMENT_GAP_MILLIS = 180_000L

    /** Elevation changes smaller than this are ignored as sensor noise. */
    private const val ELEVATION_NOISE_THRESHOLD_METERS = 1.0

    private fun Double.degreesToRadians(): Double = this * PI / 180.0

    fun haversineMeters(a: GeoPoint, b: GeoPoint): Double {
        val dLat = (b.latitude - a.latitude).degreesToRadians()
        val dLng = (b.longitude - a.longitude).degreesToRadians()
        val lat1 = a.latitude.degreesToRadians()
        val lat2 = b.latitude.degreesToRadians()
        val h = (sin(dLat / 2).pow(2) + cos(lat1) * cos(lat2) * sin(dLng / 2).pow(2))
            .coerceIn(0.0, 1.0)
        return 2 * EARTH_RADIUS_METERS * atan2(sqrt(h), sqrt(1 - h))
    }

    fun isPlausibleSegment(from: GeoPoint, to: GeoPoint): Boolean {
        val millis = to.recordedAtEpochMillis - from.recordedAtEpochMillis
        if (millis <= 0L) return false
        if (millis > MAX_SEGMENT_GAP_MILLIS) return true
        val distance = haversineMeters(from, to)
        return distance / (millis / 1000.0) <= MAX_PLAUSIBLE_SPEED_MPS
    }

    /** True when [from] to [to] spans a recording gap, not real movement. */
    fun isGapSegment(from: GeoPoint, to: GeoPoint): Boolean =
        to.recordedAtEpochMillis - from.recordedAtEpochMillis > MAX_SEGMENT_GAP_MILLIS

    /**
     * Drops glitch points by judging each candidate from the last accepted
     * anchor. Pairwise filtering would also discard the honest segment that
     * returns from a teleport glitch back to the real track.
     */
    fun acceptedPoints(points: List<GeoPoint>): List<GeoPoint> {
        if (points.isEmpty()) return points
        val accepted = mutableListOf(points.first())
        for (candidate in points.drop(1)) {
            val anchor = accepted.last()
            if (isPlausibleSegment(anchor, candidate)) {
                accepted.add(candidate)
            }
        }
        return accepted
    }

    fun totalDistanceMeters(points: List<GeoPoint>): Double {
        val accepted = acceptedPoints(points)
        var total = 0.0
        for (i in 1 until accepted.size) {
            val from = accepted[i - 1]
            val to = accepted[i]
            if (!isGapSegment(from, to)) {
                total += haversineMeters(from, to)
            }
        }
        return total
    }

    fun elevationGainAndLoss(points: List<GeoPoint>): Pair<Double, Double> {
        var gain = 0.0
        var loss = 0.0
        var reference: Double? = null
        var previous: GeoPoint? = null
        for (point in acceptedPoints(points)) {
            val altitude = point.altitudeMeters ?: continue
            val prev = previous
            previous = point
            if (prev != null && isGapSegment(prev, point)) {
                // New segment after a pause: re-baseline without counting
                // the elevation change across the gap.
                reference = altitude
                continue
            }
            val ref = reference
            if (ref == null) {
                reference = altitude
                continue
            }
            val delta = altitude - ref
            if (delta >= ELEVATION_NOISE_THRESHOLD_METERS) {
                gain += delta
                reference = altitude
            } else if (delta <= -ELEVATION_NOISE_THRESHOLD_METERS) {
                loss += -delta
                reference = altitude
            }
        }
        return gain to loss
    }

    fun computeStats(
        points: List<GeoPoint>,
        startEpochMillis: Long,
        endEpochMillis: Long?
    ): ActivityStats {
        val end = endEpochMillis ?: points.lastOrNull()?.recordedAtEpochMillis ?: startEpochMillis
        val accepted = acceptedPoints(points)
        val (gain, loss) = elevationGainAndLoss(accepted)
        return ActivityStats(
            distanceMeters = totalDistanceMeters(accepted),
            elapsedSeconds = ((end - startEpochMillis) / 1000L).coerceAtLeast(0L),
            elevationGainMeters = gain,
            elevationLossMeters = loss,
            pointCount = accepted.size
        )
    }
}
