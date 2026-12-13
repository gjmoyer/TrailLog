package com.traillog.ui.history

import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.settings.AppSettings
import com.traillog.recording.RecordingState

data class HistoryUiState(
    val loading: Boolean = true,
    val activities: List<Activity> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val recording: RecordingState = RecordingState(),
    val error: String? = null
)
