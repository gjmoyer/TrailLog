package com.traillog.ui.components

import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.traillog.core.domain.model.Checkpoint
import com.traillog.core.domain.model.GeoPoint
import com.traillog.ui.theme.TrailPrimary
import com.traillog.ui.theme.TrailRoute
import com.traillog.ui.theme.TrailRouteDark
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint as OsmGeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

/**
 * OpenStreetMap rendering with osmdroid. No API key is required, and the
 * route polyline still draws when tiles cannot load offline. Route colors
 * are fixed brand colors so the path stays readable on any tile style.
 */
@Composable
fun RouteMap(
    points: List<GeoPoint>,
    modifier: Modifier = Modifier,
    checkpoints: List<Checkpoint> = emptyList(),
    currentPoint: GeoPoint? = null,
    followCurrent: Boolean = false,
    dark: Boolean = false,
    contentDescription: String? = null,
    onUserInteracted: () -> Unit = {}
) {
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }
    var lastCameraKey by remember { mutableStateOf<String?>(null) }
    // Plain (non-state) tracker: force a camera move when follow mode is
    // re-enabled, even if the current fix has not changed since the pan.
    val followTracker = remember { FollowTracker() }
    val renderTracker = remember { RenderTracker() }
    val routeColor = if (dark) TrailRouteDark else TrailRoute

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapViewRef?.onResume()
                Lifecycle.Event.ON_PAUSE -> mapViewRef?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            // Do not call mapView.onDetach() here. Compose may reuse this
            // MapView instance for a later RouteMap, and onDetach nulls the
            // osmdroid repository's map reference, which crashes Marker
            // creation on reuse. Destroy-on-detach is disabled in the
            // factory below for the same reason.
        }
    }

    val effectiveModifier = if (contentDescription != null) {
        modifier.semantics { this.contentDescription = contentDescription }
    } else {
        modifier
    }

    AndroidView(
        modifier = effectiveModifier,
        factory = { ctx ->
            Configuration.getInstance().userAgentValue = ctx.packageName
            MapView(ctx).apply {
                // Compose detaches and reattaches AndroidViews during
                // navigation. With the default destroy mode, detach nulls
                // the repository map and later Marker creation crashes.
                setDestroyMode(false)
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                setOnTouchListener { view, event ->
                    if (event.action == android.view.MotionEvent.ACTION_DOWN) {
                        view.performClick()
                        onUserInteracted()
                    }
                    false
                }
                minZoomLevel = 3.0
                maxZoomLevel = 19.0
                val center = currentPoint ?: points.firstOrNull()
                if (center != null) {
                    controller.setZoom(15.0)
                    controller.setCenter(center.toOsm())
                    followTracker.autoCentered = true
                }
            }.also { mapViewRef = it }
        },
        update = { mapView ->
            val ctx = mapView.context
            val density = ctx.resources.displayMetrics.density
            // The recording ticker recomposes every second with the same
            // inputs; rebuilding every overlay then is wasted jank on
            // long routes. Rebuild only when an input actually changed.
            val needsRebuild = renderTracker.points !== points ||
                renderTracker.checkpoints !== checkpoints ||
                renderTracker.currentPoint != currentPoint ||
                renderTracker.routeColor != routeColor
            if (needsRebuild) {
            mapView.overlays.clear()

            if (points.size >= 2) {
                val osmPoints = decimated(points).map { it.toOsm() }
                val casing = Polyline().apply {
                    setPoints(osmPoints)
                    paint.apply {
                        isAntiAlias = true
                        color = android.graphics.Color.WHITE
                        alpha = 230
                        strokeWidth = 9f * density
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                    }
                }
                val route = Polyline().apply {
                    setPoints(osmPoints)
                    paint.apply {
                        isAntiAlias = true
                        color = routeColor.toArgb()
                        strokeWidth = 5f * density
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                    }
                }
                mapView.overlays.add(casing)
                mapView.overlays.add(route)

                addMarker(mapView, points.first(), TrailPrimary, "Start")
                addMarker(mapView, points.last(), TrailPrimary, "Finish")
            }

            checkpoints.forEach { checkpoint ->
                val geo = GeoPoint(
                    latitude = checkpoint.latitude ?: return@forEach,
                    longitude = checkpoint.longitude ?: return@forEach,
                    recordedAtEpochMillis = checkpoint.capturedAtEpochMillis
                )
                addMarker(
                    mapView = mapView,
                    point = geo,
                    tint = Color(0xFFAF5E14),
                    title = checkpoint.name
                )
            }

            if (currentPoint != null) {
                addMarker(
                    mapView = mapView,
                    point = currentPoint,
                    tint = TrailPrimary,
                    title = "You are here"
                )
            }
            renderTracker.points = points
            renderTracker.checkpoints = checkpoints
            renderTracker.currentPoint = currentPoint
            renderTracker.routeColor = routeColor
            }

            val cameraKey = if (followCurrent && currentPoint != null) {
                if (!followTracker.wasFollowing) {
                    followTracker.epoch++
                }
                followTracker.wasFollowing = true
                "follow-${currentPoint.recordedAtEpochMillis}-${followTracker.epoch}"
            } else if (points.size >= 2) {
                followTracker.wasFollowing = false
                // Fit once from the first point. Including the growing size
                // would refit on every new GPS point and fight manual pans.
                // Gated on size >= 2 so the key is not consumed by the
                // single-point state before a route exists to fit.
                "fit-${points.first().latitude}-${points.first().longitude}"
            } else if (currentPoint != null && !followTracker.autoCentered) {
                // Idle map with no route yet: center once on the first fix
                // so the map does not sit at world zoom waiting for a tap.
                // Later pans are left alone until follow is re-enabled.
                followTracker.wasFollowing = false
                followTracker.autoCentered = true
                "idle-center-${currentPoint.recordedAtEpochMillis}"
            } else {
                followTracker.wasFollowing = false
                null
            }
            if (cameraKey != null && cameraKey != lastCameraKey) {
                lastCameraKey = cameraKey
                // Defer until the view has a size. Calling zoomToBoundingBox
                // during attach, before layout, can spin forever inside
                // osmdroid's projection math with a zero-sized map.
                mapView.post {
                    if (mapView.width > 0 && mapView.height > 0) {
                        applyCamera(mapView, points, currentPoint, followCurrent)
                    } else {
                        mapView.post {
                            applyCamera(mapView, points, currentPoint, followCurrent)
                        }
                    }
                }
            }
            mapView.invalidate()
        }
    )
}

/** Stride-sample long routes so polyline drawing stays cheap. */
private fun decimated(points: List<GeoPoint>, maxPoints: Int = 1_500): List<GeoPoint> {
    if (points.size <= maxPoints) return points
    val stride = maxOf(1, points.size / maxPoints)
    return points.filterIndexed { index, _ -> index % stride == 0 || index == points.lastIndex }
}

/** Last rendered inputs, kept outside snapshot state; see RouteMap. */
private class RenderTracker {
    var points: List<GeoPoint>? = null
    var checkpoints: List<Checkpoint>? = null
    var currentPoint: GeoPoint? = null
    var routeColor: Color = Color.Unspecified
}

/** Mutable follow-mode tracker kept outside snapshot state; see RouteMap. */
private class FollowTracker {
    var wasFollowing: Boolean = false
    var epoch: Int = 0
    var autoCentered: Boolean = false
}

private fun applyCamera(
    mapView: MapView,
    points: List<GeoPoint>,
    currentPoint: GeoPoint?,
    followCurrent: Boolean
) {
    if (mapView.width <= 0 || mapView.height <= 0) return
    if (followCurrent && currentPoint != null) {
        mapView.controller.animateTo(currentPoint.toOsm(), 17.0, 400L)
    } else if (points.size >= 2) {
        val bounds = org.osmdroid.util.BoundingBox.fromGeoPoints(points.map { it.toOsm() })
        mapView.zoomToBoundingBox(bounds, true, 48)
    } else if (points.isEmpty() && currentPoint != null) {
        mapView.controller.animateTo(currentPoint.toOsm(), 16.0, 400L)
    }
}

private fun addMarker(
    mapView: MapView,
    point: GeoPoint,
    tint: Color,
    title: String
) {
    val ctx = mapView.context
    val marker = Marker(mapView).apply {
        position = point.toOsm()
        this.title = title
        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        icon = ContextCompat.getDrawable(ctx, com.traillog.R.drawable.ic_marker_pin)
            ?.mutate()
            ?.apply { setTint(tint.toArgb()) }
    }
    mapView.overlays.add(marker)
}

private fun GeoPoint.toOsm(): OsmGeoPoint = OsmGeoPoint(latitude, longitude)
