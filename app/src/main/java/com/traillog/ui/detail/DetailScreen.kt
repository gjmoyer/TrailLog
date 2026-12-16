package com.traillog.ui.detail

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Thunderstorm
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.traillog.core.domain.format.Formatters
import com.traillog.core.domain.gpx.GpxExporter
import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.ActivityPhoto
import com.traillog.core.domain.model.TrackPoint
import com.traillog.core.domain.model.Weather
import com.traillog.core.domain.settings.DistanceUnits
import com.traillog.ui.components.ElevationChart
import com.traillog.ui.components.RouteMap
import com.traillog.ui.components.SectionHeader
import com.traillog.ui.components.TrailCard
import com.traillog.ui.components.activityColor
import com.traillog.ui.components.activityTypeIcon
import com.traillog.ui.components.formatCoordinate
import com.traillog.ui.components.formatDateTime
import com.traillog.ui.components.formatTime
import com.traillog.ui.components.metricText
import com.traillog.ui.theme.TrailBreakpoints
import com.traillog.ui.theme.resolveDarkTheme
import com.traillog.ui.theme.tabular
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    onBack: () -> Unit,
    onDeleted: () -> Unit,
    onOpenRecord: () -> Unit
) {
    val context = LocalContext.current
    val viewModel: DetailViewModel = koinViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val activity = state.activity
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf("") }
    var selectedPhoto by remember { mutableStateOf<ActivityPhoto?>(null) }
    val scope = rememberCoroutineScope()
    val dark = resolveDarkTheme(state.settings.themeMode)

    var fullMap by remember { mutableStateOf(false) }
    val route = remember(state.points) { state.points.map { it.point } }
    if (fullMap && activity != null) {
        Dialog(
            onDismissRequest = { fullMap = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(Modifier.fillMaxSize()) {
                RouteMap(
                    points = route,
                    checkpoints = state.checkpoints,
                    dark = dark,
                    modifier = Modifier.fillMaxSize(),
                    contentDescription = "Full map of ${activity.title}"
                )
                MapAction(Icons.Rounded.Close, "Close map", Modifier.align(Alignment.TopEnd)) {
                    fullMap = false
                }
            }
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Activity details", style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (activity != null) {
                        IconButton(
                            onClick = {
                                scope.launch {
                                    val text = withContext(Dispatchers.IO) {
                                        summaryText(activity, state.points, state.settings.units)
                                    }
                                    shareText(context, activity.title, text)
                                }
                            }
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = "Share activity summary")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            when {
                state.loading -> DetailLoading()
                activity == null -> Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "Activity not found",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "This activity may have been deleted.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                    Button(onClick = onBack) { Text("Back to activities") }
                }
                else -> {
                    val units = state.settings.units
                    val elapsed = activity.elapsedSeconds.takeIf { it > 0 } ?: remember(
                        route, activity.startEpochMillis, activity.endEpochMillis
                    ) {
                        com.traillog.core.domain.model.TrackMath.computeStats(
                            route, activity.startEpochMillis, activity.endEpochMillis
                        ).elapsedSeconds
                    }
                    LazyColumn(
                        modifier = Modifier.widthIn(max = TrailBreakpoints.DetailMaxWidth).fillMaxSize(),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        if (state.isLiveRecording) {
                            item {
                                Surface(
                                    onClick = onOpenRecord,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.tertiaryContainer
                                ) {
                                    Text(
                                        "Recording in progress · Open recorder",
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            }
                        }
                        if (route.isNotEmpty()) {
                            item {
                                BoxWithConstraints(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)) {
                                    RouteMap(
                                        points = route,
                                        checkpoints = state.checkpoints,
                                        dark = dark,
                                        modifier = Modifier.fillMaxWidth().height((maxWidth * 0.63f).coerceIn(200.dp, 274.dp)),
                                        contentDescription = "Map of ${activity.title}, " +
                                            Formatters.formatDistance(activity.distanceMeters, units)
                                    )
                                    MapAction(Icons.Rounded.Fullscreen, "Expand map", Modifier.align(Alignment.TopEnd)) {
                                        fullMap = true
                                    }
                                }
                            }
                        }
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    val accent = activityColor(activity.type)
                                    Icon(activityTypeIcon(activity.type), null, Modifier.size(19.dp), tint = accent)
                                    Text(activity.type.label, style = MaterialTheme.typography.labelLarge, color = accent)
                                    if (!activity.placeName.isNullOrBlank()) {
                                        Text(
                                            "·  ${activity.placeName}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        activity.title,
                                        style = MaterialTheme.typography.headlineSmall,
                                        modifier = Modifier.weight(1f).semantics { heading() }
                                    )
                                    IconButton(onClick = {
                                        renameText = activity.title
                                        showRenameDialog = true
                                    }) {
                                        Icon(Icons.Outlined.Edit, "Rename activity", Modifier.size(21.dp),
                                            tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Text(
                                    formatDateTime(activity.startEpochMillis),
                                    style = MaterialTheme.typography.bodyMedium.tabular(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        item { ActivityStats(activity, elapsed, units) }
                        item {
                            Column {
                                SectionHeader("Elevation profile")
                                TrailCard {
                                    ElevationChart(
                                        trackPoints = state.points,
                                        units = units,
                                        dark = dark,
                                        modifier = Modifier.fillMaxWidth().height(176.dp)
                                    )
                                }
                            }
                        }
                        if (state.photos.isNotEmpty()) {
                            item {
                                Column {
                                    SectionHeader("Photos")
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        items(state.photos, key = { it.id }) { photo ->
                                            AsyncImage(
                                                model = File(photo.filePath),
                                                contentScale = ContentScale.Crop,
                                                contentDescription = "Activity photo from ${formatTime(photo.capturedAtEpochMillis)}",
                                                modifier = Modifier
                                                    .size(96.dp)
                                                    .clip(MaterialTheme.shapes.medium)
                                                    .clickable { selectedPhoto = photo }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (state.checkpoints.isNotEmpty()) {
                            item {
                                Column {
                                    SectionHeader("Checkpoints")
                                    TrailCard {
                                        Column {
                                            state.checkpoints.forEachIndexed { index, checkpoint ->
                                                Row(
                                                    modifier = Modifier.padding(16.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Filled.Flag,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.tertiary
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(checkpoint.name, style = MaterialTheme.typography.titleSmall)
                                                        val coords = checkpoint.latitude?.let { lat ->
                                                            checkpoint.longitude?.let { lng -> formatCoordinate(lat, lng) }
                                                        }
                                                        Text(
                                                            text = buildString {
                                                                append(formatTime(checkpoint.capturedAtEpochMillis))
                                                                if (coords != null) {
                                                                    append(" · ")
                                                                    append(coords)
                                                                }
                                                            },
                                                            style = MaterialTheme.typography.bodySmall,
                                                            fontFamily = FontFamily.Monospace,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                                if (index < state.checkpoints.lastIndex) {
                                                    HorizontalDivider(
                                                        modifier = Modifier.padding(horizontal = 16.dp),
                                                        color = MaterialTheme.colorScheme.outlineVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            Column {
                                SectionHeader("Weather at start")
                                WeatherCard(
                                    weatherState = state.weather,
                                    units = units,
                                    onRetry = { viewModel.reload() }
                                )
                            }
                        }
                        item {
                            TrailCard {
                                ActionRow(Icons.Filled.Download, "Export GPX") {
                                    scope.launch {
                                        try {
                                            val file = withContext(Dispatchers.IO) {
                                                writeGpxFile(context, activity, state.points)
                                            }
                                            shareGpxFile(context, file, activity)
                                        } catch (error: Exception) {
                                            Toast.makeText(
                                                context, "GPX export failed: ${error.message}", Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                }
                                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                                ActionRow(Icons.Rounded.CalendarToday, "Add to calendar") {
                                    addToCalendar(context, activity, units)
                                }
                            }
                        }
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                if (state.isLiveRecording) {
                                    Text(
                                        text = "This activity is recording now. Finish or discard it before deleting.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    TextButton(onClick = { showDeleteConfirm = true }) {
                                        Icon(
                                            Icons.Filled.Delete,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                        Text(
                                            "Delete activity",
                                            color = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.padding(start = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename activity") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it.take(120) },
                    label = { Text("Title") },
                    singleLine = true,
                    isError = renameText.isBlank(),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.rename(renameText)
                        showRenameDialog = false
                    },
                    enabled = renameText.isNotBlank()
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete this activity?") },
            text = { Text("The route, photos, and checkpoints will be removed from this device. This cannot be undone here.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.delete(onDeleted)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }

    selectedPhoto?.let { photo ->
        AlertDialog(
            onDismissRequest = { selectedPhoto = null },
            confirmButton = {
                TextButton(onClick = { selectedPhoto = null }) { Text("Close") }
            },
            text = {
                AsyncImage(
                    model = File(photo.filePath),
                    contentDescription = "Activity photo from ${formatTime(photo.capturedAtEpochMillis)}",
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                )
            }
        )
    }
}

@Composable
private fun MapAction(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        modifier = modifier.padding(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = CircleShape,
        shadowElevation = 3.dp
    ) {
        IconButton(onClick = onClick) { Icon(icon, label) }
    }
}

@Composable
private fun ActionRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun ActivityStats(activity: Activity, elapsed: Long, units: DistanceUnits) {
    val pace = if (activity.distanceMeters > 50.0) elapsed / (activity.distanceMeters / 1000.0) else null
    TrailCard {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 17.dp)) {
            val available = maxWidth.value / androidx.compose.ui.platform.LocalDensity.current.fontScale
            val columns = when {
                available >= 560 -> 4
                available >= 220 -> 2
                else -> 1
            }
            FlowRow(
                Modifier.fillMaxWidth(),
                maxItemsInEachRow = columns,
                verticalArrangement = Arrangement.spacedBy(20.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Metric(Icons.Rounded.Route, "Distance",
                    Formatters.formatDistance(activity.distanceMeters, units), Modifier.weight(1f))
                Metric(Icons.Outlined.Schedule, "Time",
                    Formatters.formatDuration(elapsed), Modifier.weight(1f))
                Metric(Icons.Rounded.Terrain, "Elevation gain",
                    Formatters.formatElevation(activity.elevationGainMeters, units), Modifier.weight(1f))
                Metric(Icons.Rounded.Speed, "Avg pace",
                    Formatters.formatPace(pace, units), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Metric(icon: ImageVector, label: String, value: String, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            metricText(value),
            style = MaterialTheme.typography.headlineSmall.tabular(),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 24.sp)
        )
    }
}

@Composable
private fun DetailLoading() {
    val skeletonColor = MaterialTheme.colorScheme.surfaceContainerHigh
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(MaterialTheme.shapes.large)
                .background(skeletonColor, MaterialTheme.shapes.large)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(skeletonColor, MaterialTheme.shapes.medium)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(2) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(96.dp)
                        .clip(MaterialTheme.shapes.large)
                        .background(skeletonColor, MaterialTheme.shapes.large)
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(MaterialTheme.shapes.large)
                .background(skeletonColor, MaterialTheme.shapes.large)
        )
    }
}

@Composable
private fun WeatherCard(
    weatherState: WeatherUiState,
    units: DistanceUnits,
    onRetry: () -> Unit
) {
    TrailCard {
        when (weatherState) {
            WeatherUiState.Loading -> Column(modifier = Modifier.padding(16.dp)) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = "Loading weather…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp)
                )
            }
            is WeatherUiState.Failed -> Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = weatherState.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = onRetry, modifier = Modifier.padding(top = 8.dp)) {
                    Text("Retry weather")
                }
            }
            is WeatherUiState.Ready -> {
                val weather = weatherState.weather
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Icon(
                        imageVector = weatherIcon(weather.weatherCode),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = weather.summary ?: "Unknown conditions",
                            style = MaterialTheme.typography.titleMedium
                        )
                        val details = buildString {
                            weather.temperatureCelsius?.let { temp ->
                                val display = if (units == DistanceUnits.IMPERIAL) {
                                    temp * 9.0 / 5.0 + 32.0
                                } else {
                                    temp
                                }
                                append("${display.toInt()}°" + if (units == DistanceUnits.IMPERIAL) "F" else "C")
                            }
                            weather.windSpeedKmh?.let { wind ->
                                if (isNotEmpty()) append(" · ")
                                append("Wind ")
                                append(Formatters.formatSpeed(wind, units))
                            }
                            weather.precipitationMm?.let { precip ->
                                if (isNotEmpty()) append(" · ")
                                if (units == DistanceUnits.IMPERIAL) {
                                    append("${formatFixedLocal(precip / 25.4, 2)} in rain")
                                } else {
                                    append("${formatFixedLocal(precip, 1)} mm rain")
                                }
                            }
                        }
                        if (details.isNotEmpty()) {
                            Text(
                                text = details,
                                style = MaterialTheme.typography.bodyMedium.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatFixedLocal(value: Double, decimals: Int): String {
    var factor = 1L
    repeat(decimals) { factor *= 10L }
    val scaled = kotlin.math.round(value * factor.toDouble()).toLong()
    val sign = if (scaled < 0L) "-" else ""
    val absolute = kotlin.math.abs(scaled)
    val intPart = absolute / factor
    val fraction = (absolute % factor).toString().padStart(decimals, '0')
    return if (decimals == 0) "$sign$intPart" else "$sign$intPart.$fraction"
}

private fun weatherIcon(code: Int?): ImageVector = when (code) {
    0 -> Icons.Filled.WbSunny
    71, 73, 75, 77, 85, 86 -> Icons.Filled.AcUnit
    51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> Icons.Filled.WaterDrop
    95, 96, 99 -> Icons.Filled.Thunderstorm
    else -> Icons.Filled.Cloud
}

private fun summaryText(
    activity: Activity,
    points: List<TrackPoint>,
    units: DistanceUnits
): String {
    val stats = com.traillog.core.domain.model.TrackMath.computeStats(
        points.map { it.point },
        activity.startEpochMillis,
        activity.endEpochMillis
    )
    val elapsed = activity.elapsedSeconds.takeIf { it > 0L } ?: stats.elapsedSeconds
    return buildString {
        appendLine(activity.title)
        appendLine("${activity.type.label} · ${formatDateTime(activity.startEpochMillis)}")
        activity.placeName?.let { appendLine(it) }
        appendLine("Distance: ${Formatters.formatDistance(activity.distanceMeters, units)}")
        appendLine("Time: ${Formatters.formatDuration(elapsed)}")
        appendLine("Elevation gain: ${Formatters.formatElevation(activity.elevationGainMeters, units)}")
        append("Recorded with TrailLog")
    }
}

private fun shareText(context: Context, title: String, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "Share activity"))
}

private fun writeGpxFile(
    context: Context,
    activity: Activity,
    points: List<TrackPoint>
): File {
    val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val safeTitle = activity.title.replace(Regex("[^A-Za-z0-9._-]"), "_").take(60)
    val file = File(exportDir, "${safeTitle.ifBlank { "activity" }}.gpx")
    file.writeText(GpxExporter.export(activity, points))
    return file
}

private fun shareGpxFile(context: Context, file: File, activity: Activity) {
    val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file
    )
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/gpx+xml"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "${activity.title} GPX")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Export GPX"))
}

private fun addToCalendar(context: Context, activity: Activity, units: DistanceUnits) {
    val intent = Intent(Intent.ACTION_INSERT).apply {
        data = CalendarContract.Events.CONTENT_URI
        putExtra(CalendarContract.Events.TITLE, activity.title)
        putExtra(CalendarContract.Events.EVENT_LOCATION, activity.placeName ?: "")
        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, activity.startEpochMillis)
        putExtra(
            CalendarContract.EXTRA_EVENT_END_TIME,
            activity.endEpochMillis ?: (activity.startEpochMillis + 3_600_000L)
        )
        putExtra(
            CalendarContract.Events.DESCRIPTION,
            "Recorded with TrailLog · ${Formatters.formatDistance(activity.distanceMeters, units)}"
        )
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No calendar app found on this device.", Toast.LENGTH_LONG).show()
    }
}
