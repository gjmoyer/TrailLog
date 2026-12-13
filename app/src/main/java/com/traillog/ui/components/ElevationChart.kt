package com.traillog.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.traillog.core.domain.format.Formatters
import com.traillog.core.domain.model.TrackPoint
import com.traillog.core.domain.settings.DistanceUnits
import com.traillog.ui.theme.TrailRoute
import com.traillog.ui.theme.TrailRouteDark
import com.traillog.ui.theme.tabular

/**
 * Animated elevation profile drawn with Canvas. Supports drag and tap
 * scrubbing with a readout pill, and exposes gain and loss to TalkBack.
 */
@Composable
fun ElevationChart(
    trackPoints: List<TrackPoint>,
    units: DistanceUnits,
    dark: Boolean,
    modifier: Modifier = Modifier
) {
    val samples = remember(trackPoints) {
        trackPoints.mapNotNull { trackPoint ->
            trackPoint.point.altitudeMeters?.let { altitude ->
                Sample(trackPoint.distanceFromStartMeters, altitude)
            }
        }
    }
    val lineColor = if (dark) TrailRouteDark else TrailRoute

    if (samples.size < 2) {
        Card(
            modifier = modifier,
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = "Elevation data is not available for this activity.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }

    val minAltitude = samples.minOf { it.altitude }
    val maxAltitude = samples.maxOf { it.altitude }
    val totalDistance = samples.last().distance
    val gain = remember(samples) { elevationGain(samples) }
    val loss = remember(samples) { elevationLoss(samples) }

    val progress = remember { Animatable(0f) }
    LaunchedEffect(trackPoints.size) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMillis = 600))
    }

    var scrubFraction by remember { mutableFloatStateOf(Float.NaN) }
    val haptics = LocalHapticFeedback.current
    var lastTickBucket by remember { mutableFloatStateOf(-1f) }

    BoxWithConstraints(
        modifier = modifier.semantics {
            contentDescription =
                "Elevation chart. Gain ${Formatters.formatElevation(gain, units)}, " +
                    "loss ${Formatters.formatElevation(loss, units)}, " +
                    "highest ${Formatters.formatElevation(maxAltitude, units)}."
        }
    ) {
        val chartWidth = maxWidth
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 8.dp)
                .pointerInput(samples) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val fraction = (change.position.x / size.width).coerceIn(0f, 1f)
                        scrubFraction = fraction
                        val bucket = (fraction * 4).toInt()
                        if (bucket != lastTickBucket.toInt()) {
                            lastTickBucket = bucket.toFloat()
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                }
                .pointerInput(samples) {
                    detectTapGestures { offset ->
                        scrubFraction = (offset.x / size.width).coerceIn(0f, 1f)
                    }
                }
        ) {
            val left = 12f
            val right = size.width - 12f
            val top = 18f
            val bottom = size.height - 18f
            val range = (maxAltitude - minAltitude).takeIf { it > 0.0 } ?: 1.0
            val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
            val gridColor = Color.Gray.copy(alpha = 0.35f)
            listOf(0f, 0.5f, 1f).forEach { fraction ->
                val y = top + (bottom - top) * fraction
                drawLine(gridColor, Offset(left, y), Offset(right, y), strokeWidth = 1f, pathEffect = dash)
            }

            fun pointAt(sample: Sample): Offset {
                val xFraction = if (totalDistance > 0) (sample.distance / totalDistance).toFloat() else 0f
                val yFraction = ((sample.altitude - minAltitude) / range).toFloat()
                return Offset(
                    x = left + xFraction * (right - left),
                    y = bottom - yFraction * (bottom - top)
                )
            }

            val fraction = progress.value
            val visibleCount = fraction * (samples.size - 1)
            val fullPoints = samples.take(visibleCount.toInt() + 1)
            val linePath = Path()
            fullPoints.forEachIndexed { index, sample ->
                val point = pointAt(sample)
                if (index == 0) linePath.moveTo(point.x, point.y) else linePath.lineTo(point.x, point.y)
            }
            if (visibleCount > fullPoints.size - 1 && fullPoints.isNotEmpty() && fullPoints.size < samples.size) {
                val index = fullPoints.size - 1
                val from = pointAt(samples[index])
                val to = pointAt(samples[index + 1])
                val local = visibleCount - index
                linePath.lineTo(from.x + (to.x - from.x) * local, from.y + (to.y - from.y) * local)
            }

            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(right * (0.5f + 0.5f * fraction), bottom)
                lineTo(left, bottom)
                close()
            }
            // Fill is rebuilt from the visible points only.
            val properFill = Path()
            fullPoints.forEachIndexed { index, sample ->
                val point = pointAt(sample)
                if (index == 0) properFill.moveTo(point.x, point.y) else properFill.lineTo(point.x, point.y)
            }
            if (fullPoints.isNotEmpty()) {
                val lastVisible = pointAt(fullPoints.last())
                properFill.lineTo(lastVisible.x, bottom)
                properFill.lineTo(left, bottom)
                properFill.close()
            }
            drawPath(properFill, lineColor.copy(alpha = 0.18f))
            drawPath(fillPath, Color.Transparent)
            drawPath(
                path = linePath,
                color = lineColor,
                style = Stroke(width = 5f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            )

            if (!scrubFraction.isNaN()) {
                val sample = sampleAtFraction(samples, scrubFraction)
                val marker = pointAt(sample)
                drawLine(
                    color = lineColor.copy(alpha = 0.55f),
                    start = Offset(marker.x, top),
                    end = Offset(marker.x, bottom),
                    strokeWidth = 2f
                )
                drawCircle(color = lineColor, radius = 9f, center = marker)
                drawCircle(color = Color.White, radius = 4f, center = marker)
            }
        }

        Text(
            text = Formatters.formatElevation(maxAltitude, units),
            style = MaterialTheme.typography.labelSmall.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 4.dp)
        )
        Text(
            text = Formatters.formatElevation(minAltitude, units),
            style = MaterialTheme.typography.labelSmall.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 4.dp)
        )

        if (!scrubFraction.isNaN()) {
            val sample = sampleAtFraction(samples, scrubFraction)
            val pillX = (chartWidth * scrubFraction - 52.dp).coerceIn(8.dp, (chartWidth - 120.dp).coerceAtLeast(8.dp))
            Text(
                text = "${Formatters.formatDistance(sample.distance, units)} · " +
                    Formatters.formatElevation(sample.altitude, units),
                style = MaterialTheme.typography.labelMedium.tabular(),
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = pillX, y = 8.dp)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

private data class Sample(val distance: Double, val altitude: Double)

private fun sampleAtFraction(samples: List<Sample>, fraction: Float): Sample {
    val total = samples.last().distance.takeIf { it > 0 } ?: return samples.first()
    val target = total * fraction
    val next = samples.firstOrNull { it.distance >= target } ?: return samples.last()
    val index = samples.indexOf(next)
    if (index == 0) return next
    val previous = samples[index - 1]
    val span = next.distance - previous.distance
    val local = if (span > 0) ((target - previous.distance) / span).toFloat() else 0f
    return Sample(
        distance = target,
        altitude = previous.altitude + (next.altitude - previous.altitude) * local
    )
}

private fun elevationGain(samples: List<Sample>): Double {
    var gain = 0.0
    var reference: Double? = null
    for (sample in samples) {
        val ref = reference
        if (ref == null) {
            reference = sample.altitude
        } else if (sample.altitude - ref >= 1.0) {
            gain += sample.altitude - ref
            reference = sample.altitude
        }
    }
    return gain
}

private fun elevationLoss(samples: List<Sample>): Double {
    var loss = 0.0
    var reference: Double? = null
    for (sample in samples) {
        val ref = reference
        if (ref == null) {
            reference = sample.altitude
        } else if (ref - sample.altitude >= 1.0) {
            loss += ref - sample.altitude
            reference = sample.altitude
        }
    }
    return loss
}
