package com.traillog.core.domain.gpx

import com.traillog.core.domain.format.formatFixed
import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.GeoPoint
import com.traillog.core.domain.model.TrackMath
import com.traillog.core.domain.model.TrackPoint
import kotlin.time.Instant

/**
 * Builds a GPX 1.1 document for an activity. Pure string logic so it can be
 * unit tested in common code and reused by the share/export feature.
 * Coordinates always use a dot decimal separator regardless of locale.
 */
object GpxExporter {

    fun export(activity: Activity, points: List<TrackPoint>): String {
        val builder = StringBuilder()
        builder.appendLine("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
        builder.appendLine("<gpx version=\"1.1\" creator=\"TrailLog\" xmlns=\"http://www.topografix.com/GPX/1/1\">")
        builder.appendLine("  <metadata>")
        builder.appendLine("    <name>${escapeXml(activity.title)}</name>")
        builder.appendLine("    <time>${Instant.fromEpochMilliseconds(activity.startEpochMillis)}</time>")
        builder.appendLine("  </metadata>")
        builder.appendLine("  <trk>")
        builder.appendLine("    <name>${escapeXml(activity.title)}</name>")
        builder.appendLine("    <type>${activity.type.name.lowercase()}</type>")
        // Glitch points stay out, and pause gaps start a new segment so
        // players do not draw a straight jump across the pause.
        val accepted = acceptedTrackPoints(points)
        if (accepted.isEmpty()) {
            builder.appendLine("    <trkseg>")
            builder.appendLine("    </trkseg>")
        } else {
            var previous: TrackPoint? = null
            for (trackPoint in accepted) {
                val prev = previous
                if (prev == null) {
                    builder.appendLine("    <trkseg>")
                } else if (TrackMath.isGapSegment(prev.point, trackPoint.point)) {
                    builder.appendLine("    </trkseg>")
                    builder.appendLine("    <trkseg>")
                }
                val point = trackPoint.point
                val lat = formatFixed(point.latitude, 6)
                val lng = formatFixed(point.longitude, 6)
                builder.appendLine("      <trkpt lat=\"$lat\" lon=\"$lng\">")
                point.altitudeMeters?.let { altitude ->
                    builder.appendLine("        <ele>${formatFixed(altitude, 1)}</ele>")
                }
                builder.appendLine(
                    "        <time>${Instant.fromEpochMilliseconds(point.recordedAtEpochMillis)}</time>"
                )
                builder.appendLine("      </trkpt>")
                previous = trackPoint
            }
            builder.appendLine("    </trkseg>")
        }
        builder.appendLine("  </trk>")
        builder.appendLine("</gpx>")
        return builder.toString()
    }

    /** Same anchor rule as [TrackMath.acceptedPoints], keeping rows intact. */
    private fun acceptedTrackPoints(points: List<TrackPoint>): List<TrackPoint> {
        val accepted = mutableListOf<TrackPoint>()
        var anchor: GeoPoint? = null
        for (trackPoint in points) {
            val from = anchor
            if (from == null || TrackMath.isPlausibleSegment(from, trackPoint.point)) {
                accepted.add(trackPoint)
                anchor = trackPoint.point
            }
        }
        return accepted
    }

    private fun escapeXml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
