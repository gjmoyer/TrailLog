package com.traillog.core.domain.gpx

import com.traillog.core.domain.format.formatFixed
import com.traillog.core.domain.model.Activity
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
        builder.appendLine("    <trkseg>")
        for (trackPoint in points) {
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
        }
        builder.appendLine("    </trkseg>")
        builder.appendLine("  </trk>")
        builder.appendLine("</gpx>")
        return builder.toString()
    }

    private fun escapeXml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
