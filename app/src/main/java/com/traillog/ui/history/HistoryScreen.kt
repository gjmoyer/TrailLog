package com.traillog.ui.history

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.traillog.R
import com.traillog.core.domain.format.Formatters
import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.ActivityType
import com.traillog.core.domain.settings.DistanceUnits
import com.traillog.recording.RecordingState
import com.traillog.recording.RecordingStatus
import com.traillog.ui.components.TrailLogBrand
import com.traillog.ui.components.activityTypeIcon
import com.traillog.ui.components.metricText
import com.traillog.ui.theme.TrailBreakpoints
import com.traillog.ui.theme.tabular
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

private enum class SortOrder(val label: String) {
    NEWEST("Newest"), OLDEST("Oldest"), DISTANCE("Distance"), TIME("Duration")
}

internal val Activity.durationSeconds: Long?
    get() = elapsedSeconds.takeIf { it > 0L }
        ?: endEpochMillis?.let { ((it - startEpochMillis) / 1000L).coerceAtLeast(0L) }

@Composable
fun HistoryScreen(onOpenActivity: (Long) -> Unit, onOpenRecord: () -> Unit) {
    val viewModel: HistoryViewModel = koinViewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val activities = uiState.activities
    val units = uiState.settings.units
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val grid = rememberLazyGridState()
    var searchActive by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedType by rememberSaveable { mutableStateOf<ActivityType?>(null) }
    var order by rememberSaveable { mutableStateOf(SortOrder.NEWEST) }
    val visibleTypes = remember(activities) {
        ActivityType.entries.filter { type -> activities.any { it.type == type } }
    }
    val selected = selectedType?.takeIf { it in visibleTypes }
    val filtered = remember(activities, query, selected, order) {
        val matches = activities.filter { activity ->
            (selected == null || activity.type == selected) &&
                (query.isBlank() ||
                    activity.title.contains(query, ignoreCase = true) ||
                    activity.placeName?.contains(query, ignoreCase = true) == true ||
                    activity.type.label.contains(query, ignoreCase = true))
        }
        when (order) {
            SortOrder.NEWEST -> matches.sortedByDescending { it.startEpochMillis }
            SortOrder.OLDEST -> matches.sortedBy { it.startEpochMillis }
            SortOrder.DISTANCE -> matches.sortedByDescending { it.distanceMeters }
            SortOrder.TIME -> matches.sortedByDescending { it.durationSeconds }
        }
    }
    fun closeSearch() {
        searchActive = false
        query = ""
        grid.requestScrollToItem(0)
    }
    BackHandler(enabled = searchActive) { closeSearch() }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { innerPadding ->
        BoxWithConstraints(
            Modifier.fillMaxSize().padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            val typing = searchActive && WindowInsets.isImeVisible
            val short = maxHeight < 520.dp
            val gutter = if (maxWidth < 380.dp) 16.dp else 20.dp
            val columns = if (maxWidth >= 700.dp && LocalDensity.current.fontScale <= 1.3f) 2 else 1
            Column(Modifier.widthIn(max = TrailBreakpoints.ExpandedWidth).fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = gutter).heightIn(min = if (short) 64.dp else 76.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (searchActive) {
                        val requester = remember { FocusRequester() }
                        val focusManager = LocalFocusManager.current
                        OutlinedTextField(
                            value = query,
                            onValueChange = {
                                query = it
                                grid.requestScrollToItem(0)
                            },
                            modifier = Modifier.weight(1f).focusRequester(requester),
                            placeholder = { Text("Title, place or type") },
                            leadingIcon = { Icon(Icons.Rounded.Search, null) },
                            trailingIcon = if (query.isNotEmpty()) {
                                {
                                    IconButton(onClick = {
                                        query = ""
                                        grid.requestScrollToItem(0)
                                    }) {
                                        Icon(Icons.Rounded.Close, "Clear search")
                                    }
                                }
                            } else null,
                            singleLine = true,
                            shape = MaterialTheme.shapes.large,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() })
                        )
                        TextButton(onClick = ::closeSearch) { Text("Cancel") }
                        LaunchedEffect(Unit) { requester.requestFocus() }
                    } else {
                        TrailLogBrand(Modifier.weight(1f))
                        IconButton(onClick = {
                            searchActive = true
                            grid.requestScrollToItem(0)
                        }) {
                            Box(
                                Modifier.size(44.dp).background(MaterialTheme.colorScheme.surfaceContainerLow, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Search, "Search activities", Modifier.size(26.dp))
                            }
                        }
                    }
                }

                // A newly inserted grid item can be above the restored scroll
                // anchor. Keep the return-to-recording action outside the list.
                if (!typing && uiState.recording.status != RecordingStatus.IDLE) {
                    Box(Modifier.padding(horizontal = gutter).padding(bottom = 12.dp)) {
                        RecordingBanner(uiState.recording, units, onOpenRecord)
                    }
                }
                LazyVerticalGrid(
                    state = grid,
                    modifier = Modifier.fillMaxSize(),
                    columns = GridCells.Fixed(columns),
                    contentPadding = PaddingValues(start = gutter, end = gutter, bottom = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when {
                        uiState.loading -> item(span = { GridItemSpan(maxLineSpan) }) { LoadingCards() }
                        uiState.error != null -> item(span = { GridItemSpan(maxLineSpan) }) {
                            EmptyMessage("Couldn’t load activities", uiState.error.orEmpty(), "Retry", viewModel::retry)
                        }
                        activities.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) {
                            Column {
                                ValleyBanner {
                                    Text("Your first trail", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                                }
                                EmptyMessage(
                                    "No activities yet",
                                    "Start a hike, run, ride or walk. Your route, stats and photos will appear here.",
                                    "Start recording",
                                    onOpenRecord
                                )
                            }
                        }
                        else -> {
                            if (filtered.isNotEmpty() && !typing) {
                                item(key = "summary", span = { GridItemSpan(maxLineSpan) }) {
                                    MonthlySummary(filtered, units)
                                }
                            }
                            if (!typing) {
                                item(key = "list-title", span = { GridItemSpan(maxLineSpan) }) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            if (query.isBlank()) "Activities" else "Results",
                                            style = MaterialTheme.typography.headlineSmall,
                                            modifier = Modifier.weight(1f).semantics { heading() }
                                        )
                                        if (activities.size > 1) {
                                            SortButton(order) {
                                                order = it
                                                grid.requestScrollToItem(0)
                                            }
                                        }
                                    }
                                }
                            }
                            if (visibleTypes.size >= 2) {
                                stickyHeader(key = "filters") {
                                    TypeFilters(visibleTypes, selected) {
                                        selectedType = it
                                        grid.requestScrollToItem(0)
                                    }
                                }
                            }
                            if (filtered.isEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    EmptyMessage(
                                        "No matching activities",
                                        "Try a different name, place or activity type.",
                                        "Clear filters"
                                    ) {
                                        selectedType = null
                                        closeSearch()
                                    }
                                }
                            }
                            items(filtered, key = { it.id }) { activity ->
                                // Don't cache an incomplete track for a session still in progress.
                                val live = uiState.recording.activityId == activity.id
                                val points = if (live) {
                                    emptyList()
                                } else {
                                    viewModel.sparklineFor(activity.id).collectAsStateWithLifecycle().value
                                }
                                ActivityCard(
                                    activity = activity,
                                    points = points,
                                    units = units,
                                    live = live,
                                    onOpen = { onOpenActivity(activity.id) },
                                    onDelete = {
                                        scope.launch {
                                            val data = viewModel.prepareDelete(activity.id) ?: return@launch
                                            val result = snackbar.showSnackbar(
                                                "Activity deleted", "Undo", duration = SnackbarDuration.Long
                                            )
                                            if (result == SnackbarResult.ActionPerformed) viewModel.restore(data)
                                            else viewModel.purgePhotoFiles(data)
                                        }
                                    },
                                    modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SortButton(order: SortOrder, onSort: (SortOrder) -> Unit) {
    var showMenu by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { showMenu = true }, contentPadding = PaddingValues(horizontal = 4.dp)) {
            Icon(Icons.AutoMirrored.Rounded.Sort, "Sort activities", Modifier.size(18.dp))
            Text(order.label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 5.dp))
            Icon(Icons.Rounded.ExpandMore, null, Modifier.size(18.dp))
        }
        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            SortOrder.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    trailingIcon = {
                        if (option == order) Icon(Icons.Rounded.Check, "Selected")
                    },
                    onClick = {
                        showMenu = false
                        onSort(option)
                    }
                )
            }
        }
    }
}

@Composable
private fun TypeFilters(
    types: List<ActivityType>,
    selected: ActivityType?,
    onSelect: (ActivityType?) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().background(colors.background).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        (listOf(null) + types).forEach { type ->
            val active = type == selected
            FilterChip(
                selected = active,
                onClick = { onSelect(type) },
                modifier = Modifier.heightIn(min = 40.dp),
                label = { Text(type?.label ?: "All", style = MaterialTheme.typography.labelLarge) },
                leadingIcon = type?.let {
                    { Icon(activityTypeIcon(it), null, Modifier.size(19.dp)) }
                },
                shape = CircleShape,
                border = if (active) null else BorderStroke(1.dp, colors.outlineVariant),
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = colors.surfaceContainerLow,
                    labelColor = colors.onSurface,
                    iconColor = colors.onSurfaceVariant,
                    selectedContainerColor = colors.primary,
                    selectedLabelColor = colors.onPrimary,
                    selectedLeadingIconColor = colors.onPrimary
                )
            )
        }
    }
}

@Composable
private fun MonthlySummary(activities: List<Activity>, units: DistanceUnits) {
    var month by remember { mutableStateOf(YearMonth.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            month = YearMonth.now()
        }
    }
    val entries = remember(activities, month) {
        val zone = ZoneId.systemDefault()
        activities.filter {
            YearMonth.from(Instant.ofEpochMilli(it.startEpochMillis).atZone(zone)) == month
        }
    }
    val distance = remember(entries, units) {
        Formatters.formatDistance(entries.sumOf { it.distanceMeters }, units)
    }
    val time = remember(entries) {
        Formatters.formatDuration(entries.sumOf { it.durationSeconds ?: 0L })
    }
    val mint = Color(0xFFB8E9CD)
    ValleyBanner {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(Icons.Outlined.CalendarToday, null, Modifier.size(15.dp), tint = mint)
            Text(
                "THIS MONTH",
                style = MaterialTheme.typography.labelSmall,
                color = mint,
                letterSpacing = 1.5.sp
            )
        }
        Text(
            metricText(distance, 0.55f),
            modifier = Modifier.padding(top = 3.dp, bottom = 12.dp),
            color = Color.White,
            style = MaterialTheme.typography.displaySmall.tabular()
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Route, null, Modifier.size(17.dp), tint = mint)
                Text(
                    "${entries.size} ${if (entries.size == 1) "activity" else "activities"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.Schedule, "Total time", Modifier.size(16.dp), tint = mint)
                Text(time, style = MaterialTheme.typography.labelMedium.tabular(), color = Color.White)
            }
        }
    }
}

@Composable
private fun ValleyBanner(content: @Composable () -> Unit) {
    val forest = Color(0xFF0B342B)
    BoxWithConstraints(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(forest)
            .semantics(mergeDescendants = true) {}
    ) {
        // Anchor the artwork to the right edge so unfolded screens keep the
        // entire mountain panorama, and let the text set the minimum height.
        val wide = maxWidth >= 500.dp
        val extraContrast = LocalDensity.current.fontScale > 1.15f || maxWidth < 320.dp
        Image(
            painterResource(R.drawable.alpine_valley),
            contentDescription = null,
            contentScale = ContentScale.FillHeight,
            alignment = Alignment.CenterEnd,
            modifier = Modifier.matchParentSize()
        )
        Box(
            Modifier.matchParentSize().background(
                Brush.horizontalGradient(
                    0f to forest.copy(alpha = if (wide) 1f else 0.78f),
                    0.38f to forest.copy(alpha = if (wide || extraContrast) 0.95f else 0.52f),
                    0.77f to forest.copy(alpha = if (extraContrast) 0.58f else 0f)
                )
            )
        )
        Column(
            Modifier.heightIn(min = if (wide) 186.dp else 152.dp)
                .padding(horizontal = if (wide) 30.dp else 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.Center
        ) { content() }
    }
}

@Composable
private fun RecordingBanner(recording: RecordingState, units: DistanceUnits, onClick: () -> Unit) {
    val paused = recording.status == RecordingStatus.PAUSED
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(Modifier.size(10.dp).background(MaterialTheme.colorScheme.tertiary, CircleShape))
            Text(
                "${if (paused) "Paused" else "Recording"} · " +
                    "${Formatters.formatDuration(recording.elapsedSeconds)} · " +
                    Formatters.formatDistance(recording.distanceMeters, units),
                style = MaterialTheme.typography.titleSmall.tabular(),
                modifier = Modifier.weight(1f)
            )
            Icon(Icons.Rounded.ChevronRight, "Open recorder")
        }
    }
}

@Composable
private fun LoadingCards() {
    val transition = rememberInfiniteTransition(label = "history_skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "history_skeleton_alpha"
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(4) { index ->
            Box(
                Modifier.fillMaxWidth().height(if (index == 0) 152.dp else 114.dp).alpha(alpha)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.large)
            )
        }
    }
}

@Composable
private fun EmptyMessage(title: String, description: String, action: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(
            description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Button(onClick = onClick) { Text(action) }
    }
}
