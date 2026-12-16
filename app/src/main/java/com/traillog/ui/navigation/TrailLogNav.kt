package com.traillog.ui.navigation

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.traillog.recording.RecordingManager
import com.traillog.recording.RecordingStatus
import com.traillog.ui.capture.CaptureScreen
import com.traillog.ui.detail.DetailScreen
import com.traillog.ui.history.HistoryScreen
import com.traillog.ui.record.RecordScreen
import com.traillog.ui.settings.SettingsScreen
import com.traillog.ui.theme.TrailBreakpoints
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

@Serializable
data object HistoryDest

@Serializable
data object RecordDest

@Serializable
data object SettingsDest

@Serializable
data class DetailDest(val activityId: Long)

@Serializable
data class CaptureDest(val mode: String)

private data class TopLevelDestination(
    val label: String,
    val icon: ImageVector?,
    val route: Any,
    val selected: Boolean
)

@Composable
fun TrailLogNav(
    deepLinkUri: StateFlow<Uri?>,
    onDeepLinkConsumed: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val pendingDeepLink by deepLinkUri.collectAsStateWithLifecycle()

    LaunchedEffect(pendingDeepLink) {
        val uri = pendingDeepLink ?: return@LaunchedEffect
        when (uri.host) {
            "record" -> {
                // Pop to the start destination explicitly first. A single
                // navigate with popUpTo + restoreState silently no-ops when
                // a Detail destination is on top of the stack.
                navController.popBackStack<HistoryDest>(inclusive = false, saveState = true)
                navController.navigate(RecordDest) {
                    launchSingleTop = true
                    restoreState = true
                }
            }
            "activity" -> {
                val id = uri.pathSegments.firstOrNull()?.toLongOrNull()
                if (id != null) {
                    navController.navigate(DetailDest(id)) { launchSingleTop = true }
                }
            }
            else -> Unit
        }
        onDeepLinkConsumed()
    }

    fun navigateTopLevel(route: Any) {
        navController.navigate(route) {
            popUpTo<HistoryDest> { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val destinations = listOf(
        TopLevelDestination(
            label = "Activities",
            icon = Icons.Rounded.Timeline,
            route = HistoryDest,
            selected = destination?.hasRoute<HistoryDest>() == true
        ),
        TopLevelDestination(
            label = "Record",
            icon = null,
            route = RecordDest,
            selected = destination?.hasRoute<RecordDest>() == true
        ),
        TopLevelDestination(
            label = "Settings",
            icon = Icons.Outlined.Settings,
            route = SettingsDest,
            selected = destination?.hasRoute<SettingsDest>() == true
        )
    )
    val isTopLevel = destinations.any { it.selected }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= TrailBreakpoints.MediumWidth && isTopLevel

        @Composable
        fun NavGraphContent() {
            NavHost(
                navController = navController,
                startDestination = HistoryDest,
                modifier = Modifier.fillMaxSize()
            ) {
                composable<HistoryDest> {
                    HistoryScreen(
                        onOpenActivity = { activityId ->
                            navController.navigate(DetailDest(activityId))
                        },
                        onOpenRecord = { navigateTopLevel(RecordDest) }
                    )
                }
                composable<RecordDest> {
                    RecordScreen(
                        onOpenCapture = { mode ->
                            navController.navigate(CaptureDest(mode))
                        },
                        onActivityFinished = { activityId ->
                            navController.navigate(DetailDest(activityId)) {
                                launchSingleTop = true
                            }
                        }
                    )
                }
                composable<SettingsDest> {
                    SettingsScreen()
                }
                composable<DetailDest> {
                    DetailScreen(
                        onBack = { navController.popBackStack() },
                        onDeleted = {
                            navController.navigate(HistoryDest) {
                                popUpTo<HistoryDest> { inclusive = false }
                                launchSingleTop = true
                            }
                        },
                        onOpenRecord = { navigateTopLevel(RecordDest) }
                    )
                }
                composable<CaptureDest> { entry ->
                    val route = entry.toRoute<CaptureDest>()
                    CaptureScreen(
                        initialMode = route.mode,
                        onClose = { navController.popBackStack() },
                        onCheckpointSaved = { navController.popBackStack() }
                    )
                }
            }
        }

        // Keep the graph in one place as the window folds or changes size.
        val railWidth = 88.dp
        val navigationColor = MaterialTheme.colorScheme.surfaceContainerLow
        val divider = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail && isTopLevel && !WindowInsets.isImeVisible) {
                    Surface(color = navigationColor) {
                        Column {
                            HorizontalDivider(color = divider)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                                    .selectableGroup(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                destinations.forEach { item ->
                                    DestinationTab(item, Modifier.weight(1f)) { navigateTopLevel(item.route) }
                                }
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding)) {
                Box(Modifier.fillMaxSize().padding(start = if (useRail) railWidth else 0.dp)) {
                    NavGraphContent()
                }
                if (useRail) {
                    Row(Modifier.width(railWidth).fillMaxHeight().background(navigationColor)) {
                        Column(
                            Modifier.weight(1f).verticalScroll(rememberScrollState())
                                .padding(vertical = 12.dp).selectableGroup(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            destinations.forEach { item ->
                                DestinationTab(item, Modifier.fillMaxWidth()) { navigateTopLevel(item.route) }
                            }
                        }
                        VerticalDivider(color = divider)
                    }
                }
            }
        }
    }
}

@Composable
private fun DestinationTab(item: TopLevelDestination, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val tint = if (item.selected) colors.primary else colors.onSurfaceVariant
    Box(
        modifier = modifier.heightIn(min = 76.dp)
            .selectable(selected = item.selected, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (item.selected) {
            Box(Modifier.align(Alignment.TopCenter).size(32.dp, 3.dp).background(tint, CircleShape))
        }
        Column(
            modifier = Modifier.padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Box(Modifier.height(38.dp), contentAlignment = Alignment.Center) {
                if (item.icon != null) {
                    Icon(item.icon, null, Modifier.size(26.dp), tint = tint)
                } else {
                    val manager: RecordingManager = koinInject()
                    val state by manager.state.collectAsStateWithLifecycle()
                    RecordIcon(state.status)
                }
            }
            Text(item.label, style = MaterialTheme.typography.labelMedium, color = tint)
        }
    }
}

@Composable
private fun RecordIcon(status: RecordingStatus) {
    val colors = MaterialTheme.colorScheme
    val idle = status == RecordingStatus.IDLE
    val ink = if (idle) colors.onPrimary else colors.onError
    Box(
        Modifier.size(38.dp).background(if (idle) colors.primary else colors.error, CircleShape)
            .semantics {
                if (!idle) stateDescription = if (status == RecordingStatus.PAUSED) "Paused" else "Recording"
            },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(22.dp).border(2.dp, ink, CircleShape))
        Box(Modifier.size(12.dp).background(ink, CircleShape))
    }
}
