package com.traillog.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.traillog.core.domain.format.Formatters
import com.traillog.core.domain.model.TrackMath
import com.traillog.core.domain.model.TrackPoint
import com.traillog.core.domain.settings.DistanceUnits
import com.traillog.ui.theme.TrailRoute
import com.traillog.ui.theme.TrailRouteDark
import com.traillog.ui.theme.tabular

/** Elevation by distance, with an interpolated readout on tap or drag. */
@Composable
fun ElevationChart(
    trackPoints: List<TrackPoint>,
    units: DistanceUnits,
    dark: Boolean,
    modifier: Modifier = Modifier
) {
    val samples = remember(trackPoints) {
        trackPoints.mapNotNull { point ->
            point.point.altitudeMeters?.let { Sample(point.distanceFromStartMeters, it) }
        }
    }
    val colors = MaterialTheme.colorScheme
    if (samples.size < 2 || samples.last().distance <= 0) {
        Box(modifier.padding(16.dp), contentAlignment = Alignment.Center) {
            Text(
                "No elevation profile for this route.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant
            )
        }
        return
    }

    val (gain, loss) = remember(trackPoints) { TrackMath.elevationGainAndLoss(trackPoints.map { it.point }) }
    val low = remember(samples) { samples.minOf { it.altitude } }
    val high = remember(samples) { samples.maxOf { it.altitude } }
    val distance = samples.last().distance
    val ink = if (dark) TrailRouteDark else TrailRoute
    val axis = MaterialTheme.typography.labelSmall.tabular()
    val progress = remember(samples) { Animatable(0f) }
    LaunchedEffect(samples) { progress.animateTo(1f, tween(durationMillis = 520)) }
    var fraction by remember(samples) { mutableFloatStateOf(Float.NaN) }
    val haptics = LocalHapticFeedback.current
    val current = remember(samples, fraction) {
        if (fraction.isNaN()) null else sampleAtFraction(samples, fraction)
    }

    Column(
        modifier = modifier.padding(16.dp).semantics {
            contentDescription = "Elevation chart. Gain ${Formatters.formatElevation(gain, units)}, " +
                "loss ${Formatters.formatElevation(loss, units)}, highest ${Formatters.formatElevation(high, units)}."
        }
    ) {
        // Axis labels have their own gutter so they never cover the profile.
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                Modifier.fillMaxHeight(),
                verticalArrangement = if (high == low) Arrangement.Center else Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                Text(Formatters.formatElevation(high, units), style = axis, color = colors.onSurfaceVariant)
                if (high > low) {
                    Text(Formatters.formatElevation(low, units), style = axis, color = colors.onSurfaceVariant)
                }
            }
            Box(
                Modifier.weight(1f).fillMaxHeight().padding(vertical = 8.dp)
                    .pointerInput(samples) {
                        detectTapGestures { fraction = (it.x / size.width).coerceIn(0f, 1f) }
                    }
                    .pointerInput(samples) {
                        detectHorizontalDragGestures { change, _ ->
                            change.consume()
                            val next = (change.position.x / size.width).coerceIn(0f, 1f)
                            if (fraction.isNaN() || (next * 4).toInt() != (fraction * 4).toInt()) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            fraction = next
                        }
                    }
                    .drawWithCache {
                        val w = size.width
                        val h = size.height
                        fun offset(sample: Sample): Offset {
                            val relative = if (high == low) 0.5 else (sample.altitude - low) / (high - low)
                            return Offset(w * (sample.distance / distance).toFloat(), h * (1 - relative.toFloat()))
                        }

                        val profile = Path()
                        samples.forEachIndexed { index, sample ->
                            val point = offset(sample)
                            if (index == 0) profile.moveTo(point.x, point.y) else profile.lineTo(point.x, point.y)
                        }
                        val fill = Path().apply {
                            addPath(profile)
                            lineTo(w, h)
                            lineTo(offset(samples.first()).x, h)
                            close()
                        }
                        val gradient = Brush.verticalGradient(
                            listOf(ink.copy(alpha = 0.30f), ink.copy(alpha = 0.025f))
                        )
                        val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                        val stroke = Stroke(2.3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        onDrawBehind {
                            repeat(3) { i ->
                                val y = h * i / 2
                                drawLine(colors.outlineVariant, Offset(0f, y), Offset(w, y), 1.dp.toPx(), pathEffect = dash)
                            }
                            // Reveal a cached path without re-allocating it on every frame.
                            clipRect(left = -stroke.width, top = -stroke.width,
                                right = (w + stroke.width) * progress.value, bottom = h + stroke.width) {
                                drawPath(fill, gradient)
                                drawPath(profile, ink, style = stroke)
                            }
                            current?.let { sample ->
                                val marker = offset(sample)
                                drawLine(ink, Offset(marker.x, 0f), Offset(marker.x, h), 1.dp.toPx())
                                drawCircle(ink, 5.dp.toPx(), marker)
                                drawCircle(colors.surfaceContainerLow, 2.5.dp.toPx(), marker)
                            }
                        }
                    }
            ) {
                if (current != null) {
                    Text(
                        "${Formatters.formatDistance(current.distance, units)} · ${Formatters.formatElevation(current.altitude, units)}",
                        style = axis,
                        color = colors.inverseOnSurface,
                        modifier = Modifier.align(if (current.altitude < (high + low) / 2) Alignment.TopCenter else Alignment.BottomCenter)
                            .background(colors.inverseSurface, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Start", style = axis, color = colors.onSurfaceVariant)
            Text(Formatters.formatDistance(distance, units), style = axis, color = colors.onSurfaceVariant)
        }
    }
}

private data class Sample(val distance: Double, val altitude: Double)

private fun sampleAtFraction(samples: List<Sample>, fraction: Float): Sample {
    val target = samples.last().distance * fraction
    val index = samples.binarySearchBy(target) { it.distance }
    if (index >= 0) return samples[index]
    val right = -index - 1
    if (right == 0) return samples.first()
    if (right >= samples.size) return samples.last()
    val from = samples[right - 1]
    val to = samples[right]
    val span = to.distance - from.distance
    val local = if (span > 0) (target - from.distance) / span else 0.0
    return Sample(target, from.altitude + (to.altitude - from.altitude) * local)
}
