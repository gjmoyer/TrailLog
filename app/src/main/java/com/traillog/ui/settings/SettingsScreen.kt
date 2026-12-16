package com.traillog.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.traillog.BuildConfig
import com.traillog.R
import com.traillog.biometric.biometricAvailability
import com.traillog.core.domain.settings.DistanceUnits
import com.traillog.core.domain.settings.ThemeMode
import com.traillog.ui.components.SectionHeader
import com.traillog.ui.components.TrailCard
import com.traillog.ui.theme.TrailBreakpoints
import com.traillog.ui.theme.tabular
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val viewModel: SettingsViewModel = koinViewModel()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val health by viewModel.healthState.collectAsStateWithLifecycle()

    fun biometricsReady() =
        biometricAvailability(context) == androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
    var biometricAvailable by remember { mutableStateOf(biometricsReady()) }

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
            activityRecognition = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                granted(Manifest.permission.ACTIVITY_RECOGNITION)
        )
    }

    var permissions by remember { mutableStateOf(readPermissions()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissions = readPermissions()
                biometricAvailable = biometricsReady()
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

    fun openAppSettings() {
        val uri = Uri.fromParts("package", context.packageName, null)
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri))
    }

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val wide = maxWidth >= 700.dp && LocalDensity.current.fontScale <= 1.3f
        val width = if (wide) minOf(maxWidth, TrailBreakpoints.ExpandedWidth) else minOf(maxWidth, 560.dp)
        val paneWidth = if (wide) (width - 60.dp) / 2 else width - 40.dp
        Column(
            Modifier.widthIn(max = width)
                .fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
                .padding(top = 18.dp, bottom = 32.dp)
        ) {
            Text(
                "Settings", style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(bottom = 22.dp).semantics { heading() }
            )
            FlowRow(
                maxItemsInEachRow = if (wide) 2 else 1,
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                Column(Modifier.width(paneWidth)) {
                    SectionHeader("Appearance")
                    TrailCard {
                        ThemeChooser(settings.themeMode, viewModel::setThemeMode)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            SettingsDivider()
                            SwitchRow(
                                Icons.Outlined.Palette, "Dynamic color", "Use your wallpaper colors.",
                                settings.dynamicColor, onChange = viewModel::setDynamicColor
                            )
                        }
                    }
                    SectionHeader("Distance units", Modifier.padding(top = 22.dp))
                    UnitChooser(settings.units, viewModel::setUnits)

                    SectionHeader("Recording & privacy", Modifier.padding(top = 22.dp))
                    TrailCard {
                        SwitchRow(
                            Icons.Outlined.Science, "Simulator demo points",
                            "Use a demo route instead of live GPS.",
                            settings.simulatorEnabled, onChange = viewModel::setSimulatorEnabled
                        )
                        SettingsDivider()
                        SwitchRow(
                            Icons.Outlined.Lock, "Biometric lock",
                            if (biometricAvailable) "Unlock TrailLog with your fingerprint or face."
                            else "Set up fingerprint or face unlock on your device first.",
                            settings.biometricLockEnabled,
                            enabled = biometricAvailable || settings.biometricLockEnabled,
                            onChange = viewModel::setBiometricLock
                        )
                    }
                }

                Column(Modifier.width(paneWidth)) {
                    SectionHeader("Permissions")
                    TrailCard {
                        PermissionRow(
                            Icons.Outlined.LocationOn, "Location", "Maps your route",
                            permissions.location, ::openAppSettings
                        )
                        SettingsDivider()
                        PermissionRow(
                            Icons.Outlined.Notifications, "Notifications", "Recording and sync updates",
                            permissions.notifications, ::openAppSettings
                        )
                        SettingsDivider()
                        PermissionRow(
                            Icons.Outlined.CameraAlt, "Camera", "Photos and checkpoints",
                            permissions.camera, ::openAppSettings
                        )
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            SettingsDivider()
                            PermissionRow(
                                Icons.AutoMirrored.Rounded.DirectionsWalk, "Activity recognition", "Counts steps",
                                permissions.activityRecognition, ::openAppSettings
                            )
                        }
                        if (!permissions.location || !permissions.notifications ||
                            !permissions.camera || !permissions.activityRecognition) {
                            Button(
                                onClick = {
                                    val wanted = mutableListOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION,
                                        Manifest.permission.CAMERA
                                    )
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                        wanted += Manifest.permission.ACTIVITY_RECOGNITION
                                    }
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        wanted += Manifest.permission.POST_NOTIFICATIONS
                                    }
                                    bulkPermissionLauncher.launch(wanted.toTypedArray())
                                },
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp)
                                    .heightIn(min = 48.dp)
                            ) { Text("Request permissions") }
                        }
                    }

                    SectionHeader("Connections", Modifier.padding(top = 22.dp))
                    TrailCard {
                        SettingRow(
                            Icons.Outlined.FavoriteBorder, "Health Connect",
                            when {
                                !health.checked -> "Checking availability…"
                                !health.available -> "Unavailable on this device."
                                health.granted -> "Connected · Finished workouts sync automatically."
                                else -> "Connect to save workouts and read today’s step count."
                            }
                        )
                        health.stepsToday?.let { steps ->
                            Text(
                                "$steps steps today",
                                style = MaterialTheme.typography.titleSmall.tabular(),
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                        if (health.available) {
                            TextButton(
                                onClick = {
                                    healthPermissionLauncher.launch(viewModel.healthGateway.requiredPermissions())
                                },
                                modifier = Modifier.padding(horizontal = 8.dp).padding(bottom = 6.dp)
                            ) {
                                Text(if (health.granted) "Manage Health Connect permissions" else "Connect to Health Connect")
                            }
                        }
                    }

                    SectionHeader("About", Modifier.padding(top = 22.dp))
                    TrailCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "TrailLog ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                "Maps by OpenStreetMap contributors. Places from Nominatim. Weather from Open-Meteo.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeChooser(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    val artwork = painterResource(R.drawable.alpine_valley)
    Row(
        Modifier.fillMaxWidth().padding(16.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ThemeMode.entries.forEach { mode ->
            val active = selected == mode
            Column(
                Modifier.weight(1f).clip(shape).selectable(active, role = Role.RadioButton) { onSelect(mode) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    Modifier.fillMaxWidth().height(78.dp).clip(shape)
                        .border(if (active) 2.dp else 1.dp, if (active) colors.primary else colors.outlineVariant, shape)
                ) {
                    ThemePreview(artwork, mode == ThemeMode.DARK)
                    if (mode == ThemeMode.SYSTEM) {
                        ThemePreview(artwork, true, Modifier.drawWithContent {
                            clipRect(left = size.width / 2) { this@drawWithContent.drawContent() }
                        })
                    }
                    if (active) {
                        Icon(
                            Icons.Rounded.CheckCircle, null,
                            modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp).size(20.dp)
                                .background(colors.surfaceContainerLow, CircleShape),
                            tint = colors.primary
                        )
                    }
                }
                Text(
                    mode.name.lowercase().replaceFirstChar { it.titlecase() },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (active) colors.primary else colors.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ThemePreview(artwork: Painter, dark: Boolean, modifier: Modifier = Modifier) {
    val background = if (dark) Color(0xFF14231D) else Color(0xFFF2F6F3)
    val ink = if (dark) Color(0xFFD3E9E1) else Color(0xFF254238)
    Column(
        modifier.fillMaxSize().background(background).padding(9.dp),
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        Box(Modifier.fillMaxWidth(0.42f).height(5.dp).background(ink, CircleShape))
        Image(
            artwork, contentDescription = null,
            contentScale = ContentScale.Crop, alignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxWidth().height(29.dp).clip(MaterialTheme.shapes.extraSmall)
        )
        Box(Modifier.fillMaxWidth(0.66f).height(4.dp).background(ink.copy(alpha = 0.35f), CircleShape))
    }
}

@Composable
private fun UnitChooser(selected: DistanceUnits, onSelect: (DistanceUnits) -> Unit) {
    val colors = MaterialTheme.colorScheme
    TrailCard {
        Row(
            Modifier.fillMaxWidth().selectableGroup().padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            DistanceUnits.entries.forEach { units ->
                val metric = units == DistanceUnits.METRIC
                val active = units == selected
                Column(
                    Modifier.weight(1f).clip(MaterialTheme.shapes.medium)
                        .background(if (active) colors.primary else Color.Transparent)
                        .selectable(active, role = Role.RadioButton) { onSelect(units) }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        if (metric) "Metric" else "Imperial",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (active) colors.onPrimary else colors.onSurface
                    )
                    Text(
                        if (metric) "km, m" else "mi, ft",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (active) colors.onPrimary else colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun SettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier.size(38.dp).background(colors.secondaryContainer, MaterialTheme.shapes.small),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, Modifier.size(21.dp), tint = colors.onSecondaryContainer)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        trailing()
    }
}

@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit
) {
    SettingRow(
        icon, title, subtitle,
        Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
    ) {
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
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
    SettingRow(
        icon, title, "${if (granted) "Granted" else "Not granted"} · $subtitle",
        Modifier.clickable(role = Role.Button, onClickLabel = "Open app settings", onClick = onOpenSettings)
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(19.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
