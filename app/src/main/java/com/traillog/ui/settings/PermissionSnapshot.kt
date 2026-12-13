package com.traillog.ui.settings


internal data class PermissionSnapshot(
    val location: Boolean,
    val notifications: Boolean,
    val camera: Boolean,
    val activityRecognition: Boolean
)
