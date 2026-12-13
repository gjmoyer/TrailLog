package com.traillog.ui.history

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.traillog.core.domain.format.Formatters
import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.ActivityPhoto
import com.traillog.core.domain.model.Checkpoint
import com.traillog.core.domain.model.GeoPoint
import com.traillog.core.domain.model.TrackPoint
import com.traillog.core.domain.repository.ActivityRepository
import com.traillog.core.domain.repository.SettingsRepository
import com.traillog.core.domain.settings.AppSettings
import com.traillog.recording.RecordingManager
import com.traillog.recording.RecordingState
import com.traillog.recording.RecordingStatus
import com.traillog.ui.components.ActivityTypeBadge
import com.traillog.ui.components.activityTypeIcon
import com.traillog.ui.components.formatDateTime
import com.traillog.ui.theme.TrailBreakpoints
import com.traillog.ui.theme.tabular
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import java.time.YearMonth
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    onOpenActivity: (Long) -> Unit,
    onOpenRecord: () -> Unit
) {
    val viewModel: HistoryViewModel = koinViewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Sparkline points load per card via viewModel.sparklineFor.
    var summaryMonth by remember { mutableStateOf(YearMonth.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            summaryMonth = YearMonth.now()
            kotlinx.coroutines.delay(60_000L)
        }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var searchActive by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedTypeName by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedType = selectedTypeName?.let { name ->
        runCatching { com.traillog.core.domain.model.ActivityType.valueOf(name) }.getOrNull()
    }
    val typeCounts = remember(uiState.activities) {
        com.traillog.core.domain.model.ActivityType.entries.associateWith { type ->
            uiState.activities.count { it.type == type }
        }
    }
    val visibleTypes = com.traillog.core.domain.model.ActivityType.entries
        .filter { type -> (typeCounts[type] ?: 0) > 0 }
    // A selected kind that no longer has any activities (e.g. its last one
    // was deleted) falls back to showing everything.
    val effectiveSelectedType = selectedType?.takeIf { it in visibleTypes }

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val filtered = remember(uiState.activities, query, effectiveSelectedType) {
        uiState.activities.filter { activity ->
            (effectiveSelectedType == null || activity.type == effectiveSelectedType) &&
                (query.isBlank() ||
                    activity.title.contains(query, ignoreCase = true) ||
                    activity.placeName?.contains(query, ignoreCase = true) == true ||
                    activity.type.label.contains(query, ignoreCase = true))
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            LargeTopAppBar(
                title = { Text("Activities") },
                scrollBehavior = scrollBehavior,
                actions = {
                    IconButton(onClick = {
                        searchActive = !searchActive
                        if (!searchActive) query = ""
                    }) {
                        Icon(
                            imageVector = if (searchActive) Icons.Filled.Close else Icons.Filled.Search,
                            contentDescription = if (searchActive) "Close search" else "Search activities"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
                val useGrid = maxWidth >= TrailBreakpoints.MediumWidth
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .widthIn(max = TrailBreakpoints.ExpandedWidth)
                        .fillMaxSize()
                        .nestedScroll(scrollBehavior.nestedScrollConnection)
                ) {
                    if (searchActive) {
                        SearchField(
                            query = query,
                            onQueryChange = { query = it },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }

                    if (uiState.recording.status != RecordingStatus.IDLE) {
                        RecordingBanner(
                            recording = uiState.recording,
                            units = uiState.settings.units,
                            onClick = onOpenRecord,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }

                    if (uiState.error != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = uiState.error!!,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Button(onClick = { viewModel.retry() }) {
                                    Text("Retry")
                                }
                            }
                        }
                    }

                    if (!uiState.loading && visibleTypes.size >= 2) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = effectiveSelectedType == null,
                                onClick = { selectedTypeName = null },
                                label = { Text("All") },
                                leadingIcon = {
                                    if (effectiveSelectedType == null) {
                                        Icon(
                                            Icons.Filled.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            )
                            visibleTypes.forEach { type ->
                                FilterChip(
                                    selected = effectiveSelectedType == type,
                                    onClick = { selectedTypeName = type.name },
                                    label = { Text(type.label) },
                                    leadingIcon = {
                                        if (effectiveSelectedType == type) {
                                            Icon(
                                                Icons.Filled.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        } else {
                                            Icon(
                                                activityTypeIcon(type),
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }

                    when {
                        uiState.loading -> LoadingCards()
                        uiState.activities.isEmpty() -> EmptyHistory(onOpenRecord)
                        filtered.isEmpty() -> Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (query.isNotBlank()) {
                                    "No activities match “$query”."
                                } else {
                                    "No ${effectiveSelectedType?.label.orEmpty()} activities yet."
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(24.dp)
                            )
                        }
                        else -> {
                            MonthlySummaryCard(
                                activities = filtered,
                                settings = uiState.settings,
                                month = summaryMonth,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                            if (useGrid) {
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(2),
                                    contentPadding = PaddingValues(16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    items(filtered, key = { it.id }) { activity ->
                                        ActivityCardWithSwipe(
                                            activity = activity,
                                            points = rememberSparklinePoints(viewModel, activity.id),
                                            settings = uiState.settings,
                                            onOpen = { onOpenActivity(activity.id) },
                                            onDelete = { deleted ->
                                                scope.launch {
                                                    val data = viewModel.prepareDelete(activity.id)
                                                    if (data != null) {
                                                        val result = snackbarHostState.showSnackbar(
                                                            message = "Activity deleted",
                                                            actionLabel = "Undo",
                                                            duration = androidx.compose.material3.SnackbarDuration.Long
                                                        )
                                                        if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                                                            viewModel.restore(data)
                                                        } else {
                                                            viewModel.purgePhotoFiles(data)
                                                        }
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                            } else {
                                LazyColumn(
                                    contentPadding = PaddingValues(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    items(filtered, key = { it.id }) { activity ->
                                        ActivityCardWithSwipe(
                                            activity = activity,
                                            points = rememberSparklinePoints(viewModel, activity.id),
                                            settings = uiState.settings,
                                            onOpen = { onOpenActivity(activity.id) },
                                            onDelete = { deleted ->
                                                scope.launch {
                                                    val data = viewModel.prepareDelete(activity.id)
                                                    if (data != null) {
                                                        val result = snackbarHostState.showSnackbar(
                                                            message = "Activity deleted",
                                                            actionLabel = "Undo",
                                                            duration = androidx.compose.material3.SnackbarDuration.Long
                                                        )
                                                        if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                                                            viewModel.restore(data)
                                                        } else {
                                                            viewModel.purgePhotoFiles(data)
                                                        }
                                                    }
                                                }
                                            },
                                            modifier = Modifier.animateItem()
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

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    androidx.compose.material3.TextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text("Search title, place, or type") },
        leadingIcon = {
            Icon(Icons.Filled.Search, contentDescription = null)
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Filled.Close, contentDescription = "Clear search")
                }
            }
        },
        singleLine = true,
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
private fun RecordingBanner(
    recording: RecordingState,
    units: com.traillog.core.domain.settings.DistanceUnits,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "recording_pulse")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "recording_dot_alpha"
    )
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Recording in progress. Tap to open the recorder." },
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .alpha(alpha)
                    .background(MaterialTheme.colorScheme.tertiary, androidx.compose.foundation.shape.CircleShape)
            )
            Text(
                text = "${if (recording.status == RecordingStatus.PAUSED) "Paused" else "Recording"} · " +
                    "${Formatters.formatDuration(recording.elapsedSeconds)} · " +
                    Formatters.formatDistance(recording.distanceMeters, units),
                style = MaterialTheme.typography.titleSmall.tabular(),
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
    }
}

@Composable
private fun rememberSparklinePoints(
    viewModel: HistoryViewModel,
    activityId: Long
): List<GeoPoint> {
    val points by viewModel.sparklineFor(activityId).collectAsStateWithLifecycle()
    return points
}

@Composable
private fun MonthlySummaryCard(
    activities: List<Activity>,
    settings: AppSettings,
    month: YearMonth,
    modifier: Modifier = Modifier
) {
    val zone = ZoneId.systemDefault()
    val thisMonth = activities.filter { activity ->
        YearMonth.from(java.time.Instant.ofEpochMilli(activity.startEpochMillis).atZone(zone)) == month
    }
    if (thisMonth.isEmpty()) return
    val totalDistance = thisMonth.sumOf { it.distanceMeters }
    val totalSeconds = thisMonth.sumOf { activity ->
        activity.elapsedSeconds.takeIf { it > 0L }
            ?: activity.endEpochMillis?.let { end ->
                ((end - activity.startEpochMillis) / 1000L).coerceAtLeast(0L)
            } ?: 0L
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = "This month",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                text = Formatters.formatDistance(totalDistance, settings.units),
                style = MaterialTheme.typography.headlineSmall.tabular(),
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                text = "${thisMonth.size} ${if (thisMonth.size == 1) "activity" else "activities"} · " +
                    Formatters.formatDuration(totalSeconds),
                style = MaterialTheme.typography.bodyMedium.tabular(),
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActivityCardWithSwipe(
    activity: Activity,
    points: List<GeoPoint>,
    settings: AppSettings,
    onOpen: () -> Unit,
    onDelete: (Activity) -> Unit,
    modifier: Modifier = Modifier
) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onDelete(activity)
                true
            } else {
                false
            }
        }
    )
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.errorContainer, MaterialTheme.shapes.large)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = "Delete activity",
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        },
        modifier = modifier
    ) {
        ActivityCard(
            activity = activity,
            points = points,
            settings = settings,
            onOpen = onOpen,
            onDeleteMenu = { onDelete(activity) }
        )
    }
}

@Composable
private fun ActivityCard(
    activity: Activity,
    points: List<GeoPoint>,
    settings: AppSettings,
    onOpen: () -> Unit,
    onDeleteMenu: () -> Unit
) {
    val durationSeconds = activity.elapsedSeconds.takeIf { it > 0L }
        ?: activity.endEpochMillis?.let { end ->
            ((end - activity.startEpochMillis) / 1000L).coerceAtLeast(0L)
        }
    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ActivityTypeBadge(activity.type)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activity.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(formatDateTime(activity.startEpochMillis))
                        if (!activity.placeName.isNullOrBlank()) {
                            append(" · ")
                            append(activity.placeName)
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(Formatters.formatDistance(activity.distanceMeters, settings.units))
                        append(" · ")
                        append(durationSeconds?.let { Formatters.formatDuration(it) } ?: "In progress")
                    },
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (points.size >= 2) {
                RouteSparkline(
                    points = points,
                    modifier = Modifier.size(width = 56.dp, height = 36.dp)
                )
            }
            var menuExpanded by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "More actions for ${activity.title}"
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Delete") },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDeleteMenu()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun RouteSparkline(
    points: List<GeoPoint>,
    modifier: Modifier = Modifier
) {
    val strokeColor = MaterialTheme.colorScheme.primary
    Canvas(modifier = modifier) {
        val minLat = points.minOf { it.latitude }
        val maxLat = points.maxOf { it.latitude }
        val minLng = points.minOf { it.longitude }
        val maxLng = points.maxOf { it.longitude }
        val latRange = (maxLat - minLat).takeIf { it > 0 } ?: 1.0
        val lngRange = (maxLng - minLng).takeIf { it > 0 } ?: 1.0
        val padding = 4f
        fun toOffset(point: GeoPoint): Offset = Offset(
            x = padding + ((point.longitude - minLng) / lngRange).toFloat() * (size.width - padding * 2),
            y = size.height - padding -
                ((point.latitude - minLat) / latRange).toFloat() * (size.height - padding * 2)
        )
        val path = Path()
        points.forEachIndexed { index, point ->
            val offset = toOffset(point)
            if (index == 0) path.moveTo(offset.x, offset.y) else path.lineTo(offset.x, offset.y)
        }
        drawPath(path, strokeColor, style = Stroke(width = 4f, cap = StrokeCap.Round))
    }
}

@Composable
private fun LoadingCards() {
    val transition = rememberInfiniteTransition(label = "history_skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "history_skeleton_alpha"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        repeat(3) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .alpha(alpha)
                    .background(
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        MaterialTheme.shapes.large
                    )
            )
        }
    }
}

@Composable
private fun EmptyHistory(onOpenRecord: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "No activities yet",
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = "Record your first hike, run, ride, or walk. Your route and photos will appear here, even offline.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 12.dp)
        )
        Button(
            onClick = onOpenRecord,
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.tertiary,
                contentColor = MaterialTheme.colorScheme.onTertiary
            )
        ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null)
            Text("Start recording", modifier = Modifier.padding(start = 8.dp))
        }
    }
}
