package com.traillog.ui.adaptive

import android.app.Activity
import android.graphics.Rect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker

/**
 * Hinge posture from Jetpack WindowManager. Tabletop means a horizontal
 * hinge with the device half opened. Book posture means a vertical hinge.
 * Both are false on flat phones, tablets, and most emulators.
 */
data class FoldInfo(
    val isTabletop: Boolean = false,
    val isBookPosture: Boolean = false,
    val hingeBoundsPx: Rect? = null
)

@Composable
fun rememberFoldInfo(): FoldInfo {
    val context = LocalContext.current
    val activity = context as? Activity
    var info by remember { mutableStateOf(FoldInfo()) }

    LaunchedEffect(activity) {
        val host = activity ?: return@LaunchedEffect
        val tracker = WindowInfoTracker.getOrCreate(host)
        tracker.windowLayoutInfo(host).collect { layoutInfo ->
            val feature = layoutInfo.displayFeatures
                .filterIsInstance<FoldingFeature>()
                .firstOrNull()
            info = if (feature == null) {
                FoldInfo()
            } else {
                val halfOpened = feature.state == FoldingFeature.State.HALF_OPENED
                FoldInfo(
                    isTabletop = halfOpened &&
                        feature.orientation == FoldingFeature.Orientation.HORIZONTAL,
                    isBookPosture = halfOpened &&
                        feature.orientation == FoldingFeature.Orientation.VERTICAL,
                    hingeBoundsPx = feature.bounds
                )
            }
        }
    }
    return info
}
