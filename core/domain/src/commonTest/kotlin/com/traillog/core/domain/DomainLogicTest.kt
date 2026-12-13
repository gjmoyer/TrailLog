package com.traillog.core.domain

import com.traillog.core.domain.format.Formatters
import com.traillog.core.domain.gpx.GpxExporter
import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.ActivityType
import com.traillog.core.domain.model.GeoPoint
import com.traillog.core.domain.model.TrackMath
import com.traillog.core.domain.model.TrackPoint
import com.traillog.core.domain.settings.DistanceUnits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DomainLogicTest {

    private fun point(lat: Double, lng: Double, atMillis: Long, altitude: Double? = null) =
        GeoPoint(latitude = lat, longitude = lng, altitudeMeters = altitude, recordedAtEpochMillis = atMillis)

    @Test
    fun haversineMatchesKnownDistance() {
        // One degree of latitude is about 111.32 km.
        val a = point(40.0, -105.0, 0)
        val b = point(41.0, -105.0, 60_000)
        val distance = TrackMath.haversineMeters(a, b)
        assertTrue(kotlin.math.abs(distance - 111_320.0) < 600.0, "distance was $distance")
    }

    @Test
    fun statsIgnoreGlitchSegmentsAndCountElevationGain() {
        val points = listOf(
            point(40.000, -105.000, 0, altitude = 1600.0),
            point(40.001, -105.000, 10_000, altitude = 1610.0),
            point(41.000, -105.000, 11_000, altitude = 1612.0), // teleport glitch
            point(40.002, -105.000, 20_000, altitude = 1605.0)
        )
        val stats = TrackMath.computeStats(points, startEpochMillis = 0, endEpochMillis = 20_000)
        // Two real segments of ~111 m each; the glitch segment is excluded.
        assertTrue(kotlin.math.abs(stats.distanceMeters - 222.0) < 8.0, "distance was ${stats.distanceMeters}")
        assertTrue(kotlin.math.abs(stats.elevationGainMeters - 10.0) < 0.01)
        assertTrue(kotlin.math.abs(stats.elevationLossMeters - 5.0) < 0.01)
        assertEquals(20L, stats.elapsedSeconds)
    }

    @Test
    fun statsSkipDistanceAndElevationAcrossRecordingGaps() {
        val points = listOf(
            point(40.000, -105.000, 0, altitude = 1600.0),
            point(40.001, -105.000, 10_000, altitude = 1610.0),
            // 10-minute pause, then resumed 2 km away and 100 m higher.
            point(40.019, -105.000, 610_000, altitude = 1710.0),
            point(40.020, -105.000, 620_000, altitude = 1715.0)
        )
        val stats = TrackMath.computeStats(points, startEpochMillis = 0, endEpochMillis = 620_000)
        // Only the two real ~111 m segments count; the gap adds neither
        // its ~2 km nor its ~100 m of elevation change.
        assertTrue(kotlin.math.abs(stats.distanceMeters - 222.0) < 8.0, "distance was ${stats.distanceMeters}")
        assertTrue(kotlin.math.abs(stats.elevationGainMeters - 15.0) < 0.01, "gain was ${stats.elevationGainMeters}")
        assertEquals(620L, stats.elapsedSeconds)
    }

    @Test
    fun formattersRespectUnits() {
        assertEquals("1.00 km", Formatters.formatDistance(1000.0, DistanceUnits.METRIC))
        assertEquals("1.00 mi", Formatters.formatDistance(1609.344, DistanceUnits.IMPERIAL))
        assertEquals("5:00/km", Formatters.formatPace(300.0, DistanceUnits.METRIC))
        assertEquals("1:02:03", Formatters.formatDuration(3723))
        assertEquals("2:03", Formatters.formatDuration(123))
    }

    @Test
    fun gpxExportContainsTrackPointsAndEscapesTitle() {
        val activity = Activity(
            type = ActivityType.HIKE,
            title = "Tom & Jerry <Ridge>",
            startEpochMillis = 1_700_000_000_000
        )
        val points = listOf(
            TrackPoint(
                activityId = 1,
                point = point(40.0, -105.0, 1_700_000_000_000, altitude = 1600.0),
                distanceFromStartMeters = 0.0
            ),
            TrackPoint(
                activityId = 1,
                point = point(40.001, -105.0, 1_700_000_060_000),
                distanceFromStartMeters = 111.0
            )
        )
        val gpx = GpxExporter.export(activity, points)
        assertTrue(gpx.contains("Tom &amp; Jerry &lt;Ridge&gt;"))
        assertTrue(gpx.contains("lat=\"40.000000\""))
        assertTrue(gpx.contains("<ele>1600.0</ele>"))
        assertTrue(gpx.contains("<trkpt lat=\"40.001000\""))
    }
}
