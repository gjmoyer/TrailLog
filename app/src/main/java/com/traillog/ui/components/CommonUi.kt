package com.traillog.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.DirectionsBike
import androidx.compose.material.icons.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Hiking
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.traillog.core.domain.model.ActivityType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun TrailLogBrand(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    Row(
        modifier = modifier.semantics(mergeDescendants = true) { heading() },
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // A pair of peaks framing the same sunrise as the month illustration.
        Canvas(Modifier.size(40.dp, 34.dp)) {
            val u = size.width / 40f
            drawCircle(Color(0xFFF7A94B), 5.1f * u, Offset(29f * u, 8.1f * u))
            val peaks = Path().apply {
                moveTo(0f, 30f * u)
                lineTo(14.9f * u, 4.5f * u)
                lineTo(23.4f * u, 19f * u)
                lineTo(27.5f * u, 12.3f * u)
                lineTo(39.9f * u, 30f * u)
                lineTo(33f * u, 30f * u)
                lineTo(27.6f * u, 22f * u)
                lineTo(23.3f * u, 29f * u)
                lineTo(14.9f * u, 14.5f * u)
                lineTo(6f * u, 30f * u)
                close()
                moveTo(9.8f * u, 30f * u)
                lineTo(15f * u, 21.1f * u)
                lineTo(20.2f * u, 30f * u)
                close()
            }
            drawPath(peaks, primary)
        }
        Text("TrailLog", style = MaterialTheme.typography.headlineMedium)
    }
}

fun activityTypeIcon(type: ActivityType): ImageVector = when (type) {
    ActivityType.HIKE -> Icons.Rounded.Hiking
    ActivityType.RUN -> Icons.Rounded.DirectionsRun
    ActivityType.RIDE -> Icons.Rounded.DirectionsBike
    ActivityType.WALK -> Icons.AutoMirrored.Rounded.DirectionsWalk
}

/** Keep sport colors consistent between the log, recorder and detail page. */
@Composable
fun activityColor(type: ActivityType): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return when (type) {
        ActivityType.HIKE -> if (dark) Color(0xFF80DBAC) else Color(0xFF127751)
        ActivityType.RUN -> if (dark) Color(0xFFFFB182) else Color(0xFFC34D17)
        ActivityType.RIDE -> if (dark) Color(0xFF97C8FF) else Color(0xFF266AB1)
        ActivityType.WALK -> if (dark) Color(0xFFD0B5FF) else Color(0xFF7752A6)
    }
}

@Composable
fun ActivityTypeBadge(type: ActivityType, modifier: Modifier = Modifier, badgeSize: Dp = 40.dp) {
    val color = activityColor(type)
    Box(
        modifier = modifier.size(badgeSize).background(color.copy(alpha = 0.12f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(activityTypeIcon(type), type.label, Modifier.size(badgeSize * 0.6f), tint = color)
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier.padding(bottom = 10.dp).semantics { heading() }
    )
}

@Composable
fun TrailCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f))
    ) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

/** A value and its unit are a single, readable text node even at large font scales. */
fun metricText(value: String, unitScale: Float = 0.67f) = buildAnnotatedString {
    val separator = value.indexOfAny(charArrayOf(' ', '/'))
    if (separator < 0) {
        append(value)
    } else {
        append(value.substring(0, separator))
        withStyle(SpanStyle(fontSize = unitScale.em, fontWeight = FontWeight.SemiBold, letterSpacing = 0.em)) {
            append(value.substring(separator))
        }
    }
}

fun formatDateTime(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("EEE, MMM d · h:mm a", Locale.getDefault()))

fun formatTime(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))

fun formatCoordinate(latitude: Double, longitude: Double): String =
    "%.4f, %.4f".format(Locale.US, latitude, longitude)
