package com.traillog.ui.detail

import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.ActivityPhoto
import com.traillog.core.domain.model.Checkpoint
import com.traillog.core.domain.model.TrackPoint
import com.traillog.core.domain.settings.AppSettings

data class DetailUiState(
    val loading: Boolean = true,
    val activity: Activity? = null,
    val points: List<TrackPoint> = emptyList(),
    val photos: List<ActivityPhoto> = emptyList(),
    val checkpoints: List<Checkpoint> = emptyList(),
    val weather: WeatherUiState = WeatherUiState.Loading,
    val settings: AppSettings = AppSettings(),
    val reloadToken: Int = 0,
    val isLiveRecording: Boolean = false
)
