package com.traillog.ui.detail

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Thunderstorm
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.traillog.core.domain.format.Formatters
import com.traillog.core.domain.gpx.GpxExporter
import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.ActivityPhoto
import com.traillog.core.domain.model.Checkpoint
import com.traillog.core.domain.model.TrackPoint
import com.traillog.core.domain.model.Weather
import com.traillog.core.domain.repository.ActivityRepository
import com.traillog.core.domain.repository.SettingsRepository
import com.traillog.core.domain.repository.WeatherRepository
import com.traillog.core.domain.settings.AppSettings
import com.traillog.core.domain.settings.DistanceUnits
import com.traillog.ui.components.ElevationChart
import com.traillog.ui.components.RouteMap
import com.traillog.ui.components.SectionHeader
import com.traillog.ui.components.StatCard
import com.traillog.ui.components.activityTypeIcon
import com.traillog.ui.components.formatCoordinate
import com.traillog.ui.components.formatDateTime
import com.traillog.ui.components.formatTime
import com.traillog.ui.theme.TrailBreakpoints
import com.traillog.ui.theme.resolveDarkTheme
import com.traillog.ui.theme.tabular
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.androidx.compose.koinViewModel
import java.io.File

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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(activity?.title ?: "Activity") },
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
                        text = "It may have been deleted. Your other activities are safe in History.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                    Button(onClick = onBack) { Text("Back to activities") }
                }
                else -> {
                    val units = state.settings.units
                    val stats = com.traillog.core.domain.model.TrackMath.computeStats(
                        state.points.map { it.point },
                        activity.startEpochMillis,
                        activity.endEpochMillis
                    )
                    LazyColumn(
                        modifier = Modifier
                            .widthIn(max = TrailBreakpoints.DetailMaxWidth)
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item {
                            if (activity.status.name == "IN_PROGRESS") {
                                Card(
                                    onClick = onOpenRecord,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp),
                                    shape = MaterialTheme.shapes.large,
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.tertiaryContainer
                                    ),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Text(
                                        text = "Recording in progress. Tap to open the recorder.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            }
                        }
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.large,
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                            ) {
                                RouteMap(
                                    points = remember(state.points) { state.points.map { it.point } },
                                    checkpoints = state.checkpoints,
                                    dark = dark,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(220.dp)
                                        .clip(MaterialTheme.shapes.large),
                                    contentDescription = "Map of ${activity.title}, " +
                                        Formatters.formatDistance(activity.distanceMeters, units)
                                )
                            }
                        }
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        activity.title,
                                        style = MaterialTheme.typography.titleLarge,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            renameText = activity.title
                                            showRenameDialog = true
                                        }
                                    ) {
                                        Icon(
                                            Icons.Filled.Edit,
                                            contentDescription = "Rename activity"
                                        )
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = formatDateTime(activity.startEpochMillis),
                                        style = MaterialTheme.typography.bodyMedium.tabular(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    AssistChip(
                                        onClick = {},
                                        label = { Text(activity.type.label) },
                                        leadingIcon = {
                                            Icon(activityTypeIcon(activity.type), contentDescription = null, modifier = Modifier.size(18.dp))
                                        }
                                    )
                                }
                                if (!activity.placeName.isNullOrBlank()) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(
                                            Icons.Filled.LocationOn,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = activity.placeName.orEmpty(),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    StatCard(
                                        label = "Distance",
                                        value = Formatters.formatDistance(activity.distanceMeters, units),
                                        modifier = Modifier.weight(1f)
                                    )
                                    StatCard(
                                        label = "Elevation gain",
                                        value = Formatters.formatElevation(activity.elevationGainMeters, units),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    StatCard(
                                        label = "Time",
                                        value = Formatters.formatDuration(
                                            activity.elapsedSeconds.takeIf { it > 0L }
                                                ?: stats.elapsedSeconds
                                        ),
                                        modifier = Modifier.weight(1f)
                                    )
                                    StatCard(
                                        label = "Avg pace",
                                        value = Formatters.formatPace(stats.averagePaceSecondsPerKm, units),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                        item {
                            Column {
                                SectionHeader("Elevation")
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.large,
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                    ),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                                ) {
                                    ElevationChart(
                                        trackPoints = state.points,
                                        units = units,
                                        dark = dark,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(180.dp)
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
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = MaterialTheme.shapes.large,
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                                    ) {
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
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            val text = withContext(Dispatchers.IO) {
                                                summaryText(activity, state.points, units)
                                            }
                                            shareText(context, activity.title, text)
                                        }
                                    }
                                ) {
                                    Icon(Icons.Filled.Share, contentDescription = null)
                                    Text("Share", modifier = Modifier.padding(start = 8.dp))
                                }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            try {
                                                val file = withContext(Dispatchers.IO) {
                                                    writeGpxFile(context, activity, state.points)
                                                }
                                                shareGpxFile(context, file, activity)
                                            } catch (error: Exception) {
                                                Toast.makeText(
                                                    context,
                                                    "GPX export failed: ${error.message}",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        }
                                    }
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = null)
                                    Text("Export GPX", modifier = Modifier.padding(start = 8.dp))
                                }
                                OutlinedButton(onClick = { addToCalendar(context, activity, units) }) {
                                    Text("Add to calendar")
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
                    onValueChange = { renameText = it },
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
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        when (weatherState) {
            WeatherUiState.Loading -> Column(modifier = Modifier.padding(16.dp)) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = "Fetching weather for this start time and place…",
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
