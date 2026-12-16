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
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.traillog.R
import com.traillog.core.domain.format.Formatters
import com.traillog.core.domain.model.ActivityType
import com.traillog.core.domain.model.GeoPoint
import com.traillog.core.domain.settings.DistanceUnits
import com.traillog.recording.RecordingManager
import com.traillog.recording.RecordingState
import com.traillog.recording.RecordingStatus
import com.traillog.ui.adaptive.rememberFoldInfo
import com.traillog.ui.components.RouteMap
import com.traillog.ui.components.activityTypeIcon
import com.traillog.ui.components.formatCoordinate
import com.traillog.ui.components.metricText
import com.traillog.ui.theme.TrailBreakpoints
import com.traillog.ui.theme.resolveDarkTheme
import com.traillog.ui.theme.tabular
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
    var followMap by rememberSaveable { mutableStateOf(true) }
    var containerWindowPos by remember { mutableStateOf(Offset.Zero) }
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

    // RecordingManager.start owns foreground-service startup.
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

    fun openSettings() {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { containerWindowPos = it.positionInWindow() }
    ) {
        val isRecordingSession = recording.status != RecordingStatus.IDLE
        val mapPoint = recording.points.lastOrNull() ?: currentFix
        val hinge = foldInfo.hingeBoundsPx
        // Hinge bounds are window coordinates; make them relative to this
        // container (which sits inside Scaffold and window insets) first.
        val tabletopTopFraction = if (hinge != null && maxHeight > 0.dp) {
            val totalPx = with(density) { maxHeight.toPx() }
            if (totalPx > 0f) {
                ((hinge.centerY() - containerWindowPos.y) / totalPx).coerceIn(0.3f, 0.7f)
            } else {
                0.5f
            }
        } else {
            0.5f
        }
        val bookLeftFraction = if (hinge != null && maxWidth > 0.dp) {
            val totalPx = with(density) { maxWidth.toPx() }
            if (totalPx > 0f) {
                ((hinge.centerX() - containerWindowPos.x) / totalPx).coerceIn(0.3f, 0.7f)
            } else {
                0.5f
            }
        } else {
            0.5f
        }

        val sideBySide = foldInfo.isBookPosture ||
            (!foldInfo.isTabletop && (maxWidth >= 700.dp || (maxWidth >= 520.dp && maxHeight < 480.dp)))
        val tallPane = sideBySide && maxHeight >= 520.dp
        val sheet = !sideBySide && !foldInfo.isTabletop
        val overlap = if (sheet) 24.dp else 0.dp
        val mapPane: @Composable (Modifier) -> Unit = { modifier ->
            Box(modifier) {
                if (mapPoint != null && (permissions.locationGranted || isRecordingSession)) {
                    RouteMap(
                        points = recording.points,
                        currentPoint = mapPoint,
                        followCurrent = followMap,
                        onUserInteracted = { followMap = false },
                        dark = dark,
                        modifier = Modifier.fillMaxSize(),
                        attributionBottomPadding = overlap,
                        contentDescription = "Map of your current location and route"
                    )
                    Surface(
                        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 16.dp + overlap),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = CircleShape,
                        shadowElevation = 3.dp
                    ) {
                        IconButton(onClick = {
                            followMap = true
                            viewModel.refreshCurrentFix()
                        }) {
                            Icon(
                                Icons.Filled.MyLocation, "Center on my location",
                                tint = if (followMap) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                } else {
                    // A world map at (0, 0) is misleading before the first fix.
                    Image(
                        painterResource(R.drawable.alpine_valley),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        alignment = Alignment.CenterEnd,
                        contentScale = ContentScale.Crop
                    )
                }
                if (isRecordingSession) {
                    RecordingStatusPill(recording, Modifier.align(Alignment.TopStart).padding(16.dp))
                } else if (permissions.locationGranted) {
                    GpsStatus(currentFix, ::openSettings, Modifier.align(Alignment.TopStart).padding(16.dp))
                }
            }
        }
        val panel: @Composable (Modifier) -> Unit = { modifier ->
            Surface(
                modifier = modifier,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = if (sheet) RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp) else RectangleShape
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Column(
                        modifier = Modifier.widthIn(max = TrailBreakpoints.RecordPanelMaxWidth)
                            .fillMaxWidth().verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (isRecordingSession) {
                            LiveControls(
                                recording = recording,
                                units = settings.units,
                                onPause = viewModel::pause,
                                onResume = viewModel::resume,
                                onFinish = viewModel::finish,
                                onOpenCapture = onOpenCapture,
                                onDiscard = { showDiscardConfirm = true }
                            )
                        } else {
                            StartControls(
                                selected = selectedType,
                                onSelect = { selectedTypeName = it.name },
                                permissions = permissions,
                                tallPane = tallPane,
                                simulator = settings.simulatorEnabled,
                                currentFix = currentFix,
                                onOpenSettings = ::openSettings,
                                onStart = {
                                    if (permissions.locationGranted) viewModel.start(selectedType)
                                    else requestPermissions()
                                }
                            )
                        }
                    }
                }
            }
        }
        when {
            foldInfo.isTabletop -> Column(Modifier.fillMaxSize()) {
                mapPane(Modifier.weight(tabletopTopFraction).fillMaxWidth())
                panel(Modifier.weight(1f - tabletopTopFraction).fillMaxWidth())
            }
            sideBySide -> Row(Modifier.fillMaxSize()) {
                val split = if (foldInfo.isBookPosture) bookLeftFraction else
                    (1f - 364.dp / this@BoxWithConstraints.maxWidth).coerceIn(0.42f, 0.64f)
                mapPane(Modifier.weight(split).fillMaxHeight())
                panel(Modifier.weight(1f - split).fillMaxHeight())
            }
            else -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(-overlap)) {
                // Reserve space for the map even when large type makes the controls scroll.
                val panelLimit = this@BoxWithConstraints.maxHeight * 0.68f
                mapPane(Modifier.weight(1f).fillMaxWidth())
                panel(Modifier.fillMaxWidth().heightIn(max = panelLimit))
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
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = CircleShape,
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
                    recording.activityType.label + if (recording.simulatorActive) " · Simulator" else "",
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
private fun GpsStatus(fix: GeoPoint?, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = CircleShape,
        shadowElevation = 2.dp
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Rounded.BarChart, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
            Text(
                if (fix == null) "Finding GPS…"
                else fix.accuracyMeters?.let { "GPS · ±${it.toInt()} m" } ?: "GPS ready",
                style = MaterialTheme.typography.labelLarge.tabular()
            )
            Icon(Icons.Rounded.ChevronRight, "Open location settings", Modifier.size(16.dp))
        }
    }
}

@Composable
private fun StartControls(
    selected: ActivityType,
    onSelect: (ActivityType) -> Unit,
    permissions: PermissionState,
    tallPane: Boolean,
    simulator: Boolean,
    currentFix: GeoPoint?,
    onOpenSettings: () -> Unit,
    onStart: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val granted = permissions.locationGranted
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            if (granted) "Ready to record" else "Record an activity",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() }
        )
        if (!granted) {
            Text(
                "Allow location access to map your route. Choose precise location for a more accurate track.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant
            )
        } else if (currentFix != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(Icons.Rounded.LocationOn, null, Modifier.size(16.dp), tint = colors.primary)
                Text(
                    formatCoordinate(currentFix.latitude, currentFix.longitude),
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = colors.onSurfaceVariant
                )
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (tallPane || maxWidth.value / LocalDensity.current.fontScale < 264) 2 else 4
        val gap = if (tallPane) 12.dp else 8.dp
        FlowRow(
            Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            maxItemsInEachRow = columns
        ) {
            ActivityType.entries.forEach { type ->
                val active = selected == type
                Surface(
                    selected = active,
                    onClick = { onSelect(type) },
                    modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                    shape = MaterialTheme.shapes.medium,
                    color = if (active) colors.primaryContainer else colors.surfaceContainer,
                    contentColor = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    border = if (active) BorderStroke(1.5.dp, colors.primary) else null
                ) {
                    Column(
                        Modifier.padding(vertical = if (tallPane) 21.dp else 13.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(activityTypeIcon(type), null, Modifier.size(if (tallPane) 36.dp else 28.dp))
                        Text(type.label, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }

    if (simulator) Notice("Simulator on · This recording will use a demo route in place of GPS.")
    if (granted && !permissions.notificationsGranted) {
        Notice("Notifications are off. Enable them in settings for recording controls on your lock screen.")
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Button(
            onClick = onStart,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = MaterialTheme.shapes.large
        ) {
            Icon(if (granted) Icons.Filled.PlayArrow else Icons.Rounded.LocationOn, null)
            Text(
                if (granted) "Start ${selected.label.lowercase()}" else "Allow location",
                modifier = Modifier.padding(start = 8.dp),
                style = MaterialTheme.typography.titleMedium
            )
        }
        if (!granted || !permissions.notificationsGranted || currentFix == null) {
            TextButton(onClick = onOpenSettings) {
                Text(if (granted) "Open app settings" else "Open location settings")
            }
        }
    }
}

@Composable
private fun Notice(text: String, isError: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = if (isError) colors.errorContainer else colors.tertiaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(if (isError) Icons.Filled.LocationOff else Icons.Filled.Info, null, Modifier.size(20.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun LiveControls(
    recording: RecordingState,
    units: DistanceUnits,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onFinish: () -> Unit,
    onOpenCapture: (String) -> Unit,
    onDiscard: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val paused = recording.status == RecordingStatus.PAUSED
    val pace = if (recording.distanceMeters > 50.0 && recording.elapsedSeconds > 0) {
        recording.elapsedSeconds / (recording.distanceMeters / 1000.0)
    } else null
    if (paused) Notice("Paused · Time and distance will continue when you resume.")
    if (recording.locationLost) {
        Notice("GPS signal lost. Time is still running. Check your location settings.", isError = true)
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth.value / LocalDensity.current.fontScale < 280
        FlowRow(
            Modifier.fillMaxWidth(),
            maxItemsInEachRow = if (stacked) 2 else 3,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LiveStat("Time", Formatters.formatDuration(recording.elapsedSeconds),
                if (stacked) Modifier.fillMaxWidth() else Modifier.weight(1f))
            LiveStat("Distance", Formatters.formatDistance(recording.distanceMeters, units), Modifier.weight(1f))
            LiveStat("Pace", Formatters.formatPace(pace, units), Modifier.weight(1f))
        }
    }
    val secondary = listOfNotNull(
        recording.altitudeMeters?.let { Formatters.formatElevation(it, units) },
        recording.accuracyMeters?.let { "GPS ±${it.toInt()} m" },
        recording.pressureHpa?.let { "${it.toInt()} hPa" },
        recording.stepsFromStart?.let { "$it steps" }
    )
    if (secondary.isNotEmpty()) {
        Text(
            secondary.joinToString("  ·  "),
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.labelMedium.tabular(),
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(
            onClick = if (paused) onResume else onPause,
            modifier = Modifier.weight(1f).heightIn(min = 54.dp),
            contentPadding = PaddingValues(8.dp),
            shape = MaterialTheme.shapes.large
        ) {
            Icon(if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, null)
            Text(if (paused) "Resume" else "Pause", Modifier.padding(start = 6.dp))
        }
        Button(
            onClick = onFinish,
            modifier = Modifier.weight(1f).heightIn(min = 54.dp),
            contentPadding = PaddingValues(8.dp),
            shape = MaterialTheme.shapes.large,
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer
            )
        ) {
            Icon(Icons.Filled.Stop, null)
            Text("Finish", Modifier.padding(start = 6.dp))
        }
    }
    HorizontalDivider(color = colors.outlineVariant)
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        LiveAction(Icons.Rounded.PhotoCamera, "Photo", colors.primary) { onOpenCapture("photo") }
        LiveAction(Icons.Rounded.QrCodeScanner, "Scan", colors.primary) { onOpenCapture("scan") }
        LiveAction(Icons.Rounded.DeleteOutline, "Discard", colors.error, onDiscard)
    }
}

@Composable
private fun LiveAction(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    TextButton(onClick = onClick, colors = ButtonDefaults.textButtonColors(contentColor = color)) {
        Icon(icon, null, Modifier.size(20.dp))
        Text(label, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun LiveStat(label: String, value: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            metricText(value),
            style = MaterialTheme.typography.headlineSmall.tabular(),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 26.sp)
        )
    }
}
