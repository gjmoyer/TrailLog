package com.traillog.ui.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.traillog.core.domain.format.Formatters
import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.ActivityType
import com.traillog.core.domain.model.GeoPoint
import com.traillog.core.domain.settings.DistanceUnits
import com.traillog.ui.components.ActivityTypeBadge
import com.traillog.ui.components.activityColor
import com.traillog.ui.components.activityTypeIcon
import com.traillog.ui.components.metricText
import com.traillog.ui.theme.tabular
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun ActivityCard(
    activity: Activity,
    points: List<GeoPoint>,
    units: DistanceUnits,
    live: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val dismissState = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        gesturesEnabled = !live,
        onDismiss = { if (it == SwipeToDismissBoxValue.EndToStart) onDelete() },
        modifier = modifier,
        backgroundContent = {
            if (dismissState.dismissDirection != SwipeToDismissBoxValue.Settled) {
                Box(
                    Modifier.fillMaxSize().background(colors.errorContainer, shape).padding(horizontal = 20.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Icon(Icons.Outlined.Delete, null, tint = colors.onErrorContainer)
                }
            }
        }
    ) {
        Card(
            onClick = onOpen,
            modifier = Modifier.fillMaxWidth(),
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.8f))
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val available = maxWidth.value / LocalDensity.current.fontScale
                val compact = available < 320
                val locale = LocalLocale.current.platformLocale
                val zone = ZoneId.systemDefault()
                val date = remember(activity.startEpochMillis, zone, locale) {
                    Instant.ofEpochMilli(activity.startEpochMillis).atZone(zone)
                        .format(DateTimeFormatter.ofPattern("MMM d · h:mm a", locale))
                }
                Row(
                    Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (compact || points.size < 2) {
                        ActivityTypeBadge(activity.type)
                    } else {
                        RoutePreview(activity.type, points)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            activity.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(end = if (live) 0.dp else 30.dp)
                        )
                        Text(
                            if (activity.placeName.isNullOrBlank()) date else "$date · ${activity.placeName}",
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 3.dp)
                        )
                        FlowRow(
                            Modifier.fillMaxWidth().padding(top = 11.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            SmallStat(
                                Icons.Rounded.Route, "Distance",
                                Formatters.formatDistance(activity.distanceMeters, units)
                            )
                            SmallStat(
                                Icons.Outlined.Schedule, "Duration",
                                activity.durationSeconds?.let(Formatters::formatDuration) ?: "In progress"
                            )
                            if (available >= 358 && !live) {
                                SmallStat(
                                    Icons.Rounded.Terrain, "Elevation gain",
                                    Formatters.formatElevation(activity.elevationGainMeters, units)
                                )
                            }
                        }
                    }
                }
                if (!live) {
                    Box(Modifier.align(Alignment.TopEnd)) {
                        var expanded by remember { mutableStateOf(false) }
                        IconButton(onClick = { expanded = true }) {
                            Icon(
                                Icons.Rounded.MoreHoriz, "More actions for ${activity.title}",
                                tint = colors.onSurfaceVariant, modifier = Modifier.size(21.dp)
                            )
                        }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            DropdownMenuItem(
                                text = { Text("Delete", color = colors.error) },
                                leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = colors.error) },
                                onClick = {
                                    expanded = false
                                    onDelete()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallStat(icon: ImageVector, label: String, value: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        // Read each label with its value when the card merges descendants.
        modifier = Modifier.padding(vertical = 1.dp).clearAndSetSemantics {
            contentDescription = "$label $value"
        }
    ) {
        Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(metricText(value, 0.9f), style = MaterialTheme.typography.titleSmall.tabular())
    }
}

@Composable
private fun RoutePreview(type: ActivityType, points: List<GeoPoint>) {
    val accent = activityColor(type)
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val shape = MaterialTheme.shapes.medium
    Box(Modifier.size(84.dp)) {
        Canvas(Modifier.fillMaxSize().clip(shape).background(accent.copy(alpha = 0.09f))) {
            // Decorative contours behind the recorded track, kept deliberately faint.
            val w = size.width
            val h = size.height
            repeat(19) { i ->
                val y = (i - 5) * h / 10
                val contour = Path().apply {
                    moveTo(0f, y)
                    cubicTo(w * .42f, y + h * .2f, w * .5f, y - h * .62f, w, y - h * .32f)
                }
                drawPath(contour, accent.copy(alpha = 0.12f), style = Stroke(0.8.dp.toPx()))
            }
            val north = points.maxOf { it.latitude }
            val west = points.minOf { it.longitude }
            val dy = north - points.minOf { it.latitude }
            val dx = points.maxOf { it.longitude } - west
            fun project(point: GeoPoint): Offset {
                val x = if (dx == 0.0) 0.5 else (point.longitude - west) / dx
                val y = if (dy == 0.0) 0.5 else (north - point.latitude) / dy
                return Offset(w * (0.15f + 0.65f * x.toFloat()), h * (0.15f + 0.48f * y.toFloat()))
            }
            val route = Path()
            points.forEachIndexed { index, point ->
                val pos = project(point)
                if (index == 0) route.moveTo(pos.x, pos.y) else route.lineTo(pos.x, pos.y)
            }
            val stroke = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawPath(route, accent, style = stroke)
            drawCircle(accent, 4.3.dp.toPx(), project(points.first()))
            drawCircle(surface, 2.dp.toPx(), project(points.first()))
        }
        Box(
            Modifier.align(Alignment.BottomEnd).offset(5.dp, 5.dp)
                .size(32.dp).background(surface, CircleShape).padding(2.dp)
                .background(accent, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(activityTypeIcon(type), type.label, Modifier.size(18.dp), tint = surface)
        }
    }
}
