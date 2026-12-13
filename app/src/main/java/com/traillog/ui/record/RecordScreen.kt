package com.traillog.ui.record

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.core.content.ContextCompat
import com.traillog.core.domain.format.Formatters
import com.traillog.core.domain.model.ActivityType
import com.traillog.core.domain.model.GeoPoint
import com.traillog.core.domain.repository.LocationProvider
import com.traillog.core.domain.repository.SettingsRepository
import com.traillog.core.domain.settings.AppSettings
import com.traillog.recording.RecordingManager
import com.traillog.recording.RecordingService
import com.traillog.recording.RecordingState
import com.traillog.recording.RecordingStatus
import com.traillog.ui.adaptive.rememberFoldInfo
import com.traillog.ui.components.RouteMap
import com.traillog.ui.components.activityTypeIcon
import com.traillog.ui.components.formatCoordinate
import com.traillog.ui.theme.TrailBreakpoints
import com.traillog.ui.theme.resolveDarkTheme
import com.traillog.ui.theme.tabular
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

@Composable
private fun rememberPermissionState(): PermissionState {
    val context = LocalContext.current
    fun read(): PermissionState {
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val notifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return PermissionState(fine || coarse, notifications)
    }
    var state by remember { mutableStateOf(read()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) state = read()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return state
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordScreen(
    onOpenCapture: (String) -> Unit,
    onActivityFinished: (Long) -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val viewModel: RecordViewModel = koinViewModel()
    val recording by viewModel.recordingState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val currentFix by viewModel.currentFix.collectAsStateWithLifecycle()
    val permissions = rememberPermissionState()
    val foldInfo = rememberFoldInfo()
    val dark = resolveDarkTheme(settings.themeMode)

    var selectedTypeName by rememberSaveable { mutableStateOf(ActivityType.HIKE.name) }
    val selectedType = runCatching { ActivityType.valueOf(selectedTypeName) }
        .getOrDefault(ActivityType.HIKE)
    var showDiscardConfirm by remember { mutableStateOf(false) }
    var serviceStartError by remember { mutableStateOf<String?>(null) }
    var followMap by rememberSaveable { mutableStateOf(true) }
    val density = LocalDensity.current
    val recordLifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(recordLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshCurrentFix()
        }
        recordLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { recordLifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(recording.status) {
        if (recording.status == RecordingStatus.RECORDING) followMap = true
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshCurrentFix()
    }

    fun requestPermissions() {
        val wanted = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            wanted += Manifest.permission.POST_NOTIFICATIONS
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            wanted += Manifest.permission.ACTIVITY_RECOGNITION
        }
        permissionLauncher.launch(wanted.toTypedArray())
    }

    LaunchedEffect(recording.status, recording.activityId) {
        if (recording.status == RecordingStatus.RECORDING && recording.activityId != null) {
            try {
                RecordingService.start(context)
            } catch (error: Exception) {
                serviceStartError = error.message ?: "Foreground service could not start"
            }
        }
    }
    val composedAtMillis = remember { System.currentTimeMillis() }
    LaunchedEffect(recording.lastFinishedActivityId) {
        val finishedId = recording.lastFinishedActivityId
        if (finishedId != null) {
            // Ignore finishes from before this screen was composed (e.g.
            // finished from the notification while on another tab): jumping
            // to that detail minutes later would be surprising.
            if (recording.lastFinishedAtMillis >= composedAtMillis) {
                onActivityFinished(finishedId)
            }
            viewModel.consumeFinishedId()
        }
    }
    DisposableEffect(recording.status, activity) {
        val window = activity?.window
        if (recording.status != RecordingStatus.IDLE) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val pace = if (recording.distanceMeters > 50.0 && recording.elapsedSeconds > 0) {
        recording.elapsedSeconds / (recording.distanceMeters / 1000.0)
    } else {
        null
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isRecordingSession = recording.status != RecordingStatus.IDLE
        val mapPoint = recording.points.lastOrNull() ?: currentFix
        val hinge = foldInfo.hingeBoundsPx
        val tabletopTopFraction = if (hinge != null && maxHeight > 0.dp) {
            val hingePx = with(density) { hinge.centerY().toFloat() }
            val totalPx = with(density) { maxHeight.toPx() }
            if (totalPx > 0f) (hingePx / totalPx).coerceIn(0.3f, 0.7f) else 0.5f
        } else {
            0.5f
        }
        val bookLeftFraction = if (hinge != null && maxWidth > 0.dp) {
            val hingePx = with(density) { hinge.centerX().toFloat() }
            val totalPx = with(density) { maxWidth.toPx() }
            if (totalPx > 0f) (hingePx / totalPx).coerceIn(0.3f, 0.7f) else 0.5f
        } else {
            0.5f
        }

        val panel: @Composable (Modifier) -> Unit = { panelModifier ->
            Surface(
                modifier = panelModifier,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = if (isRecordingSession && !foldInfo.isTabletop && !foldInfo.isBookPosture) {
                    RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                } else {
                    RoundedCornerShape(0.dp)
                },
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = TrailBreakpoints.RecordPanelMaxWidth)
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AnimatedVisibility(
                        visible = recording.status == RecordingStatus.PAUSED,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Paused. Your elapsed time is frozen until you resume.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = recording.locationLost,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "GPS signal lost. Check location settings. " +
                                    "Time keeps counting, but no new route points are arriving.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    if (!isRecordingSession && settings.simulatorEnabled) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Text(
                                    text = "Simulator demo points on. Real GPS is ignored while recording.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }

                    if (!permissions.locationGranted && !isRecordingSession) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    Icons.Filled.LocationOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Location permission needed",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Text(
                                        text = "TrailLog records your route on this device. Share precise location for the best track.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                                Button(onClick = { requestPermissions() }) {
                                    Text("Grant")
                                }
                            }
                        }
                    }

                    if (!permissions.notificationsGranted && permissions.locationGranted && !isRecordingSession) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Text(
                                    text = "Notifications are off. Android may hide the recording notification. You can enable them in system settings.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }

                    if (!isRecordingSession) {
                        Text(
                            text = if (permissions.locationGranted) "Ready to record" else "Before you start",
                            style = MaterialTheme.typography.titleMedium
                        )
                        // FlowRow wraps instead of clipping the last chip in
                        // narrow panes (for example the foldable tabletop
                        // controls pane).
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ActivityType.entries.forEach { type ->
                                FilterChip(
                                    selected = selectedType == type,
                                    onClick = { selectedTypeName = type.name },
                                    label = { Text(type.label) },
                                    leadingIcon = {
                                        Icon(
                                            activityTypeIcon(type),
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                )
                            }
                        }
                        Button(
                            onClick = {
                                if (permissions.locationGranted) {
                                    viewModel.start(selectedType)
                                } else {
                                    requestPermissions()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onTertiary
                            )
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Text(
                                "Start ${selectedType.label.lowercase()}",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                        if (currentFix != null) {
                            Text(
                                text = "GPS ${formatCoordinate(currentFix!!.latitude, currentFix!!.longitude)}" +
                                    (currentFix!!.accuracyMeters?.let { " · ±${it.toInt()} m" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(
                            onClick = {
                                val intent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                )
                                context.startActivity(intent)
                            }
                        ) {
                            Text("Open location settings")
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            LiveStat(
                                label = "Distance",
                                value = Formatters.formatDistance(recording.distanceMeters, settings.units),
                                modifier = Modifier.weight(1f)
                            )
                            LiveStat(
                                label = "Time",
                                value = Formatters.formatDuration(recording.elapsedSeconds),
                                modifier = Modifier.weight(1f)
                            )
                            LiveStat(
                                label = "Pace",
                                value = Formatters.formatPace(pace, settings.units),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        val secondary = buildString {
                            recording.altitudeMeters?.let {
                                append(Formatters.formatElevation(it, settings.units))
                            }
                            recording.accuracyMeters?.let { accuracy ->
                                if (isNotEmpty()) append(" · ")
                                append("GPS ±${accuracy.toInt()} m")
                            }
                            recording.pressureHpa?.let { pressure ->
                                if (isNotEmpty()) append(" · ")
                                append("${pressure.toInt()} hPa")
                            }
                            recording.stepsFromStart?.let { steps ->
                                if (isNotEmpty()) append(" · ")
                                append("$steps steps")
                            }
                            if (recording.simulatorActive) {
                                if (isNotEmpty()) append(" · ")
                                append("Simulator")
                            }
                        }
                        if (secondary.isNotEmpty()) {
                            Text(
                                text = secondary,
                                style = MaterialTheme.typography.bodyMedium.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (recording.status == RecordingStatus.RECORDING) {
                                Button(
                                    onClick = { viewModel.pause() },
                                    modifier = Modifier.weight(1f).heightIn(min = 52.dp)
                                ) {
                                    Icon(Icons.Filled.Pause, contentDescription = null)
                                    Text("Pause", modifier = Modifier.padding(start = 8.dp))
                                }
                            } else {
                                Button(
                                    onClick = { viewModel.resume() },
                                    modifier = Modifier.weight(1f).heightIn(min = 52.dp)
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                    Text("Resume", modifier = Modifier.padding(start = 8.dp))
                                }
                            }
                            Button(
                                onClick = { viewModel.finish() },
                                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                )
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = null)
                                Text("Finish", modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledIconButton(
                                onClick = { onOpenCapture("photo") },
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                ),
                                modifier = Modifier.size(52.dp)
                            ) {
                                Icon(Icons.Filled.PhotoCamera, contentDescription = "Take photo")
                            }
                            FilledIconButton(
                                onClick = { onOpenCapture("scan") },
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                ),
                                modifier = Modifier.size(52.dp)
                            ) {
                                Icon(Icons.Filled.QrCodeScanner, contentDescription = "Scan checkpoint code")
                            }
                            Text("Photo and checkpoint attach to this recording.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                            if (!followMap) {
                                TextButton(onClick = { followMap = true }) {
                                    Text("Recenter")
                                }
                            }
                            TextButton(onClick = { showDiscardConfirm = true }) {
                                Text("Discard", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }

        when {
            foldInfo.isTabletop -> Column(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(tabletopTopFraction).fillMaxWidth()) {
                    RouteMap(
                        points = recording.points,
                        currentPoint = mapPoint,
                        followCurrent = followMap,
                        onUserInteracted = { followMap = false },
                        dark = dark,
                        modifier = Modifier.fillMaxSize(),
                        contentDescription = "Map of your current location and route"
                    )
                    CenterOnLocationButton(
                        onClick = {
                            followMap = true
                            viewModel.refreshCurrentFix()
                        },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(16.dp)
                    )
                }
                panel(Modifier.weight(1f - tabletopTopFraction).fillMaxWidth())
            }
            foldInfo.isBookPosture -> Row(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(bookLeftFraction).fillMaxHeight()) {
                    RouteMap(
                        points = recording.points,
                        currentPoint = mapPoint,
                        followCurrent = followMap,
                        onUserInteracted = { followMap = false },
                        dark = dark,
                        modifier = Modifier.fillMaxSize(),
                        contentDescription = "Map of your current location and route"
                    )
                    CenterOnLocationButton(
                        onClick = {
                            followMap = true
                            viewModel.refreshCurrentFix()
                        },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(16.dp)
                    )
                }
                panel(Modifier.weight(1f - bookLeftFraction).fillMaxHeight())
            }
            isRecordingSession -> Box(modifier = Modifier.fillMaxSize()) {
                RouteMap(
                    points = recording.points,
                    currentPoint = mapPoint,
                    followCurrent = followMap,
                    onUserInteracted = { followMap = false },
                    dark = dark,
                    modifier = Modifier.fillMaxSize(),
                    contentDescription = "Live map following your route"
                )
                RecordingStatusPill(
                    recording = recording,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(16.dp)
                )
                CenterOnLocationButton(
                    onClick = {
                        followMap = true
                        viewModel.refreshCurrentFix()
                    },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                )
                panel(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                )
            }
            else -> Column(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    RouteMap(
                        points = recording.points,
                        currentPoint = mapPoint,
                        followCurrent = followMap,
                        onUserInteracted = { followMap = false },
                        dark = dark,
                        modifier = Modifier.fillMaxSize(),
                        contentDescription = "Map of your current location"
                    )
                    CenterOnLocationButton(
                        onClick = {
                            followMap = true
                            viewModel.refreshCurrentFix()
                        },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(16.dp)
                    )
                }
                panel(Modifier.fillMaxWidth())
            }
        }
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text("Discard this recording?") },
            text = { Text("The route, photos, and checkpoints captured so far will be deleted.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardConfirm = false
                        viewModel.discard()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) {
                    Text("Discard")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) {
                    Text("Keep recording")
                }
            }
        )
    }

    if (serviceStartError != null) {
        AlertDialog(
            onDismissRequest = { serviceStartError = null },
            title = { Text("Recording service could not start") },
            text = {
                Text(
                    "Recording would not continue safely in the background, " +
                        "so this session was not started in the service. " +
                        (serviceStartError ?: "")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        serviceStartError = null
                        viewModel.discard()
                    }
                ) {
                    Text("OK")
                }
            }
        )
    }
}

@Composable
private fun CenterOnLocationButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FilledIconButton(
        onClick = onClick,
        modifier = modifier.size(48.dp),
        colors = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.primary
        )
    ) {
        Icon(
            Icons.Filled.MyLocation,
            contentDescription = "Center on my location"
        )
    }
}

@Composable
private fun RecordingStatusPill(
    recording: RecordingState,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "record_dot")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "record_dot_alpha"
    )
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .alpha(if (recording.status == RecordingStatus.PAUSED) 1f else alpha)
                    .background(MaterialTheme.colorScheme.tertiary, CircleShape)
            )
            Text(
                text = "${if (recording.status == RecordingStatus.PAUSED) "Paused" else "Recording"} · " +
                    Formatters.formatDuration(recording.elapsedSeconds),
                style = MaterialTheme.typography.labelLarge.tabular()
            )
        }
    }
}

@Composable
private fun LiveStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall.tabular(),
            maxLines = 1
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
