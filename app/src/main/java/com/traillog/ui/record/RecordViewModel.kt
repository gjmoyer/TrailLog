package com.traillog.ui.record

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.traillog.core.domain.model.ActivityType
import com.traillog.core.domain.model.GeoPoint
import com.traillog.core.domain.repository.LocationProvider
import com.traillog.core.domain.repository.SettingsRepository
import com.traillog.core.domain.settings.AppSettings
import com.traillog.recording.RecordingManager
import com.traillog.recording.RecordingState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class RecordViewModel(
    private val recordingManager: RecordingManager,
    settingsRepository: SettingsRepository,
    private val locationProvider: LocationProvider
) : ViewModel() {

    val recordingState: StateFlow<RecordingState> = recordingManager.state
    val settings: StateFlow<AppSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    private val _currentFix = MutableStateFlow<GeoPoint?>(null)
    val currentFix: StateFlow<GeoPoint?> = _currentFix

    init {
        refreshCurrentFix()
    }

    fun refreshCurrentFix() {
        viewModelScope.launch {
            _currentFix.value = runCatching { locationProvider.currentLocation() }.getOrNull()
        }
    }

    fun start(type: ActivityType) {
        viewModelScope.launch { recordingManager.start(type) }
    }

    fun pause() = recordingManager.pause()

    fun resume() = recordingManager.resume()

    fun finish() {
        viewModelScope.launch { recordingManager.finish() }
    }

    fun discard() {
        viewModelScope.launch { recordingManager.discard() }
    }

    fun consumeFinishedId() {
        recordingManager.consumeFinishedId()
    }
}
