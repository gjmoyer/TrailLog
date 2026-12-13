package com.traillog.ui.navigation

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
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
    val icon: ImageVector,
    val route: Any,
    val isSelected: (Any?) -> Boolean,
    val isRecord: Boolean = false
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
            icon = Icons.Filled.History,
            route = HistoryDest,
            isSelected = { destination?.hasRoute<HistoryDest>() == true }
        ),
        TopLevelDestination(
            label = "Record",
            icon = Icons.Filled.FiberManualRecord,
            route = RecordDest,
            isSelected = { destination?.hasRoute<RecordDest>() == true },
            isRecord = true
        ),
        TopLevelDestination(
            label = "Settings",
            icon = Icons.Filled.Settings,
            route = SettingsDest,
            isSelected = { destination?.hasRoute<SettingsDest>() == true }
        )
    )
    val isTopLevel = destinations.any { it.isSelected(null) }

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
                composable<DetailDest> { entry ->
                    val route = entry.toRoute<DetailDest>()
                    @Suppress("UNUSED_EXPRESSION")
                    route.activityId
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

        Box(modifier = Modifier.fillMaxSize()) {
            // The rail must be drawn after the Scaffold: siblings later in
            // a Box paint on top, and the full-size Scaffold would
            // otherwise cover the rail completely.
            Scaffold(
                bottomBar = {
                    if (!useRail && isTopLevel) {
                        NavigationBar {
                            destinations.forEach { item ->
                                NavigationBarItem(
                                    selected = item.isSelected(null),
                                    onClick = { navigateTopLevel(item.route) },
                                    icon = { DestinationIcon(item = item) },
                                    label = { Text(item.label) }
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(start = if (useRail) 80.dp else 0.dp)
                ) {
                    NavGraphContent()
                }
            }
            if (useRail) {
                NavigationRail(modifier = Modifier.align(Alignment.CenterStart)) {
                    destinations.forEach { item ->
                        NavigationRailItem(
                            selected = item.isSelected(null),
                            onClick = { navigateTopLevel(item.route) },
                            icon = { DestinationIcon(item = item) },
                            label = { Text(item.label) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DestinationIcon(item: TopLevelDestination) {
    val showRecordingDot = if (item.isRecord) {
        val recordingManager: RecordingManager = koinInject()
        val state by recordingManager.state.collectAsStateWithLifecycle()
        state.status != RecordingStatus.IDLE
    } else {
        false
    }
    BadgedBox(
        badge = {
            if (showRecordingDot) {
                Badge {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(
                                MaterialTheme.colorScheme.tertiary,
                                androidx.compose.foundation.shape.CircleShape
                            )
                    )
                }
            }
        }
    ) {
        Icon(imageVector = item.icon, contentDescription = item.label)
    }
}
