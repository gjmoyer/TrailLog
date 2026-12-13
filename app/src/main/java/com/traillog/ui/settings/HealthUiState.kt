package com.traillog.ui.settings


data class HealthUiState(
    val available: Boolean = false,
    val granted: Boolean = false,
    val stepsToday: Long? = null,
    val checked: Boolean = false
)
