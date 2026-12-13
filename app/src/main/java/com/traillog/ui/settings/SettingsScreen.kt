package com.traillog.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.traillog.BuildConfig
import com.traillog.biometric.biometricAvailability
import com.traillog.core.domain.repository.SettingsRepository
import com.traillog.core.domain.settings.AppSettings
import com.traillog.core.domain.settings.DistanceUnits
import com.traillog.core.domain.settings.ThemeMode
import com.traillog.health.HealthGateway
import com.traillog.ui.components.SectionHeader
import com.traillog.ui.theme.TrailBreakpoints
import com.traillog.ui.theme.tabular
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val viewModel: SettingsViewModel = koinViewModel()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val health by viewModel.healthState.collectAsStateWithLifecycle()

    val biometricAvailable = remember(context) {
        biometricAvailability(context) == androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
    }

    fun readPermissions(): PermissionSnapshot {
        val granted = { permission: String ->
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        }
        return PermissionSnapshot(
            location = granted(Manifest.permission.ACCESS_FINE_LOCATION) ||
                granted(Manifest.permission.ACCESS_COARSE_LOCATION),
            notifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                granted(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                true
            },
            camera = granted(Manifest.permission.CAMERA),
            activityRecognition = granted("android.permission.ACTIVITY_RECOGNITION")
        )
    }

    var permissions by remember { mutableStateOf(readPermissions()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissions = readPermissions()
                viewModel.refreshHealth()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val bulkPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissions = readPermissions()
    }

    val healthPermissionLauncher = rememberLauncherForActivityResult(
        contract = androidx.health.connect.client.PermissionController
            .createRequestPermissionResultContract()
    ) {
        viewModel.refreshHealth()
    }

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    Scaffold(
        topBar = {
            LargeTopAppBar(
                title = { Text("Settings") },
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = TrailBreakpoints.ExpandedWidth)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.Top
            ) {
                SectionHeader("Appearance")
                SettingsCard {
                    SettingRow(
                        icon = Icons.Filled.Palette,
                        title = "Theme",
                        subtitle = "System follows your Android theme setting."
                    )
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            ThemeMode.entries.forEachIndexed { index, mode ->
                                SegmentedButton(
                                    selected = settings.themeMode == mode,
                                    onClick = { viewModel.setThemeMode(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                                    icon = {
                                        if (settings.themeMode == mode) {
                                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                        }
                                    },
                                    label = { Text(mode.name.lowercase().replaceFirstChar { it.titlecase() }) }
                                )
                            }
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    SwitchRow(
                        icon = Icons.Filled.Palette,
                        title = "Dynamic color",
                        subtitle = "Match your wallpaper colors on Android 12 and newer.",
                        checked = settings.dynamicColor,
                        onCheckedChange = viewModel::setDynamicColor
                    )
                }

                SectionHeader("Units")
                SettingsCard {
                    SettingRow(
                        icon = Icons.Filled.Straighten,
                        title = "Distance units",
                        subtitle = "Applies to distance, elevation, pace, and speed everywhere."
                    )
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            DistanceUnits.entries.forEachIndexed { index, units ->
                                SegmentedButton(
                                    selected = settings.units == units,
                                    onClick = { viewModel.setUnits(units) },
                                    shape = SegmentedButtonDefaults.itemShape(index, DistanceUnits.entries.size),
                                    icon = {
                                        if (settings.units == units) {
                                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                        }
                                    },
                                    label = { Text(if (units == DistanceUnits.METRIC) "Metric" else "Imperial") }
                                )
                            }
                        }
                    }
                }

                SectionHeader("Recording")
                SettingsCard {
                    SwitchRow(
                        icon = Icons.Filled.Science,
                        title = "Simulator demo points",
                        subtitle = "When on, recordings use generated demo movement instead of real GPS. Handy in the emulator, honest in the UI badge.",
                        checked = settings.simulatorEnabled,
                        onCheckedChange = viewModel::setSimulatorEnabled
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    SwitchRow(
                        icon = Icons.Filled.Lock,
                        title = "Biometric lock",
                        subtitle = if (biometricAvailable) {
                            "Require fingerprint or face unlock when the app opens."
                        } else {
                            "No biometric is enrolled on this device, so the lock is unavailable."
                        },
                        checked = settings.biometricLockEnabled,
                        enabled = biometricAvailable || settings.biometricLockEnabled,
                        onCheckedChange = viewModel::setBiometricLock
                    )
                }

                SectionHeader("Permissions")
                SettingsCard {
                    PermissionRow(
                        icon = Icons.Filled.LocationOn,
                        title = "Location",
                        subtitle = "Records your route while an activity is live.",
                        granted = permissions.location,
                        onOpenSettings = { openAppSettings(context) }
                    )
                    SettingsDivider()
                    PermissionRow(
                        icon = Icons.Filled.Notifications,
                        title = "Notifications",
                        subtitle = "Shows the recording status and when processing finishes.",
                        granted = permissions.notifications,
                        onOpenSettings = { openAppSettings(context) }
                    )
                    SettingsDivider()
                    PermissionRow(
                        icon = Icons.Filled.PhotoCamera,
                        title = "Camera",
                        subtitle = "Takes activity photos and scans checkpoint codes.",
                        granted = permissions.camera,
                        onOpenSettings = { openAppSettings(context) }
                    )
                    SettingsDivider()
                    PermissionRow(
                        icon = Icons.Filled.DirectionsWalk,
                        title = "Activity recognition",
                        subtitle = "Lets the step counter sensor report steps during recordings.",
                        granted = permissions.activityRecognition,
                        onOpenSettings = { openAppSettings(context) }
                    )
                    Column(modifier = Modifier.padding(16.dp)) {
                        Button(
                            onClick = {
                                val wanted = mutableListOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                    Manifest.permission.CAMERA,
                                    "android.permission.ACTIVITY_RECOGNITION"
                                )
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    wanted += Manifest.permission.POST_NOTIFICATIONS
                                }
                                bulkPermissionLauncher.launch(wanted.toTypedArray())
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Request permissions")
                        }
                    }
                }

                SectionHeader("Health Connect")
                SettingsCard {
                    SettingRow(
                        icon = Icons.Filled.Favorite,
                        title = "Health Connect",
                        subtitle = when {
                            !health.checked -> "Checking availability…"
                            !health.available -> "Not available on this device."
                            health.granted -> "Connected. Finished workouts are written automatically."
                            else -> "Not connected. Workouts stay inside TrailLog only."
                        }
                    )
                    if (health.stepsToday != null) {
                        Text(
                            text = "Steps today: ${health.stepsToday}",
                            style = MaterialTheme.typography.bodyMedium.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                    Column(modifier = Modifier.padding(16.dp)) {
                        Button(
                            onClick = {
                                healthPermissionLauncher.launch(
                                    viewModel.healthGateway.requiredPermissions()
                                )
                            },
                            enabled = health.available,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (health.granted) "Update Health Connect permissions" else "Connect Health Connect")
                        }
                        Text(
                            text = "TrailLog writes exercise sessions and reads today’s steps only after you grant permission here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }

                SectionHeader("About")
                SettingsCard {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "TrailLog ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Outdoor activity recorder built with Kotlin Multiplatform shared layers, Jetpack Compose, SQLDelight, Ktor, and Koin. Weather from Open-Meteo. Places from Nominatim and OpenStreetMap.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
                Box(modifier = Modifier.padding(bottom = 32.dp))
            }
        }
    }
}

private fun openAppSettings(context: android.content.Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    )
    context.startActivity(intent)
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(content = { content() })
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant
    )
}

@Composable
private fun LeadingBadge(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun SettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LeadingBadge(icon)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LeadingBadge(icon)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled
        )
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LeadingBadge(icon)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AssistChip(
            onClick = {},
            enabled = false,
            label = { Text(if (granted) "Granted" else "Not granted") },
            colors = androidx.compose.material3.AssistChipDefaults.assistChipColors(
                containerColor = if (granted) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.errorContainer
                },
                labelColor = if (granted) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onErrorContainer
                }
            )
        )
        IconButton(onClick = onOpenSettings) {
            Icon(
                Icons.Filled.OpenInNew,
                contentDescription = "Open app settings for $title"
            )
        }
    }
}
