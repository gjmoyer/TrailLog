package com.traillog.core.domain

import com.traillog.core.domain.format.Formatters
import com.traillog.core.domain.format.formatFixed
import com.traillog.core.domain.gpx.GpxExporter
import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.ActivityStatus
import com.traillog.core.domain.model.ActivityType
import com.traillog.core.domain.model.GeoPoint
import com.traillog.core.domain.model.TrackMath
import com.traillog.core.domain.model.TrackPoint
import com.traillog.core.domain.settings.DistanceUnits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DomainEdgeCasesTest {

    private fun point(
        lat: Double,
        lng: Double,
        atMillis: Long,
        altitude: Double? = null
    ): GeoPoint = GeoPoint(
        latitude = lat,
        longitude = lng,
        altitudeMeters = altitude,
        recordedAtEpochMillis = atMillis
    )

    private fun activity(title: String = "Test") = Activity(
        id = 1,
        type = ActivityType.RUN,
        title = title,
        startEpochMillis = 0,
        endEpochMillis = 60_000,
        distanceMeters = 0.0,
        elevationGainMeters = 0.0,
        elapsedSeconds = 60,
        placeName = null,
        status = ActivityStatus.COMPLETED
    )

    // ---- TrackMath edges ----

    @Test
    fun emptyAndSinglePointStatsAreZero() {
        val empty = TrackMath.computeStats(emptyList(), startEpochMillis = 1_000, endEpochMillis = 61_000)
        assertEquals(0.0, empty.distanceMeters)
        assertEquals(60L, empty.elapsedSeconds)
        assertEquals(0, empty.pointCount)
        assertNull(empty.averagePaceSecondsPerKm)

        val single = TrackMath.computeStats(
            listOf(point(40.0, -105.0, 5_000)),
            startEpochMillis = 5_000,
            endEpochMillis = null
        )
        assertEquals(0.0, single.distanceMeters)
        assertEquals(0L, single.elapsedSeconds)
        assertEquals(1, single.pointCount)
        assertNull(single.averagePaceSecondsPerKm)
    }

    @Test
    fun elapsedClampsAtZeroWhenEndPrecedesStart() {
        val stats = TrackMath.computeStats(
            listOf(point(40.0, -105.0, 0)),
            startEpochMillis = 10_000,
            endEpochMillis = 5_000
        )
        assertEquals(0L, stats.elapsedSeconds)
    }

    @Test
    fun elevationLossCountsDownhillAndIgnoresNoise() {
        val points = listOf(
            point(40.000, -105.0, 0, altitude = 100.0),
            point(40.001, -105.0, 10_000, altitude = 100.5), // below 1 m threshold
            point(40.002, -105.0, 20_000, altitude = 90.0),
            point(40.003, -105.0, 30_000, altitude = 80.0)
        )
        val (gain, loss) = TrackMath.elevationGainAndLoss(points)
        assertEquals(0.0, gain)
        assertEquals(20.0, loss)
    }

    @Test
    fun plausibilityRejectsZeroDtAndImpossibleSpeedButAcceptsGaps() {
        val a = point(40.0, -105.0, 0)
        assertFalse(TrackMath.isPlausibleSegment(a, point(40.001, -105.0, 0)))
        assertFalse(TrackMath.isPlausibleSegment(a, point(40.01, -105.0, 1_000)))
        // A long pause is a gap, not a glitch: always plausible as anchor.
        assertTrue(TrackMath.isPlausibleSegment(a, point(40.01, -105.0, 600_000)))
        assertTrue(TrackMath.isGapSegment(a, point(40.01, -105.0, 600_000)))
        assertFalse(TrackMath.isGapSegment(a, point(40.001, -105.0, 179_000)))
    }

    @Test
    fun glitchInMiddleDoesNotPoisonReturnSegment() {
        // Out-and-back: a far-away glitch point between two honest points.
        val points = listOf(
            point(40.000, -105.000, 0),
            point(40.010, -105.000, 5_000), // glitch: ~1.1 km in 5 s
            point(40.001, -105.000, 10_000),
            point(40.002, -105.000, 20_000)
        )
        val accepted = TrackMath.acceptedPoints(points)
        assertEquals(3, accepted.size)
        val stats = TrackMath.computeStats(points, startEpochMillis = 0, endEpochMillis = 20_000)
        // Two honest ~111 m segments; the glitch contributes nothing.
        assertTrue(kotlin.math.abs(stats.distanceMeters - 222.0) < 8.0, "distance was ${stats.distanceMeters}")
    }

    @Test
    fun paceIsNullAtOrBelowFiftyMeters() {
        val points = listOf(
            point(40.0000, -105.0, 0),
            point(40.0002, -105.0, 10_000) // ~22 m total
        )
        val stats = TrackMath.computeStats(points, startEpochMillis = 0, endEpochMillis = 10_000)
        assertNull(stats.averagePaceSecondsPerKm)
    }

    // ---- Formatters ----

    @Test
    fun distanceFormattingThresholds() {
        assertEquals("500 m", Formatters.formatDistance(500.0, DistanceUnits.METRIC))
        assertEquals("1.00 km", Formatters.formatDistance(1_000.0, DistanceUnits.METRIC))
        assertEquals("1.23 km", Formatters.formatDistance(1_234.0, DistanceUnits.METRIC))
        assertEquals("328 ft", Formatters.formatDistance(100.0, DistanceUnits.IMPERIAL))
        assertEquals("1.00 mi", Formatters.formatDistance(1_609.344, DistanceUnits.IMPERIAL))
    }

    @Test
    fun elevationAndSpeedFormatting() {
        assertEquals("-12 m", Formatters.formatElevation(-12.4, DistanceUnits.METRIC))
        assertEquals("10.0 km/h", Formatters.formatSpeed(10.04, DistanceUnits.METRIC))
        assertEquals("10.0 mph", Formatters.formatSpeed(16.09344, DistanceUnits.IMPERIAL))
    }

    @Test
    fun paceFormattingAndEmDashCases() {
        assertEquals("—", Formatters.formatPace(null, DistanceUnits.METRIC))
        assertEquals("—", Formatters.formatPace(0.0, DistanceUnits.METRIC))
        assertEquals("—", Formatters.formatPace(Double.NaN, DistanceUnits.METRIC))
        assertEquals("5:00/km", Formatters.formatPace(300.0, DistanceUnits.METRIC))
        assertEquals("8:03/mi", Formatters.formatPace(300.0, DistanceUnits.IMPERIAL))
    }

    @Test
    fun durationFormatting() {
        assertEquals("0:00", Formatters.formatDuration(0))
        assertEquals("1:05", Formatters.formatDuration(65))
        assertEquals("1:00:00", Formatters.formatDuration(3_600))
        assertEquals("1:01:01", Formatters.formatDuration(3_661))
        assertEquals("0:00", Formatters.formatDuration(-5))
    }

    @Test
    fun fixedDecimalFormattingIsLocaleInvariant() {
        assertEquals("40.000000", formatFixed(40.0, 6))
        assertEquals("-105.500000", formatFixed(-105.5, 6))
        assertEquals("7", formatFixed(7.4, 0))
        assertEquals("-7", formatFixed(-7.4, 0))
        assertEquals("0.05", formatFixed(0.05, 2))
    }

    // ---- GPX ----

    @Test
    fun gpxWithNoPointsHasEmptySegmentAndNoTrackPoints() {
        val gpx = GpxExporter.export(activity(), emptyList())
        assertTrue(gpx.contains("<trkseg>"))
        assertFalse(gpx.contains("<trkpt"))
        assertTrue(gpx.contains("<type>run</type>"))
    }

    @Test
    fun gpxSplitsSegmentsAtPauseGaps() {
        fun trackPoint(lat: Double, atMillis: Long) = TrackPoint(
            activityId = 1,
            point = point(lat, -105.0, atMillis),
            distanceFromStartMeters = 0.0
        )
        val points = listOf(
            trackPoint(40.000, 0),
            trackPoint(40.001, 10_000),
            trackPoint(40.005, 610_000), // 600 s pause gap
            trackPoint(40.006, 620_000)
        )
        val gpx = GpxExporter.export(activity(), points)
        assertEquals(2, gpx.split("<trkseg>").size - 1)
        assertEquals(4, gpx.split("<trkpt").size - 1)
    }

    @Test
    fun gpxExcludesGlitchPoints() {
        fun trackPoint(lat: Double, atMillis: Long) = TrackPoint(
            activityId = 1,
            point = point(lat, -105.0, atMillis),
            distanceFromStartMeters = 0.0
        )
        val points = listOf(
            trackPoint(40.000, 0),
            trackPoint(40.010, 5_000), // teleport glitch: ~1.1 km in 5 s
            trackPoint(40.001, 10_000)
        )
        val gpx = GpxExporter.export(activity(), points)
        assertEquals(1, gpx.split("<trkseg>").size - 1)
        assertEquals(2, gpx.split("<trkpt").size - 1)
    }

    @Test
    fun gpxOmitsElevationWhenAltitudeMissingAndFormatsCoordinates() {
        val points = listOf(
            TrackPoint(
                activityId = 1,
                point = point(40.0, -105.0, 0),
                distanceFromStartMeters = 0.0
            ),
            TrackPoint(
                activityId = 1,
                point = point(40.001, -105.0, 10_000, altitude = 1600.0),
                distanceFromStartMeters = 111.0
            )
        )
        val gpx = GpxExporter.export(activity(), points)
        assertEquals(2, gpx.split("<trkpt").size - 1)
        assertEquals(1, gpx.split("<ele>").size - 1)
        assertTrue(gpx.contains("lat=\"40.000000\""))
        assertTrue(gpx.contains("<ele>1600.0</ele>"))
    }
}
