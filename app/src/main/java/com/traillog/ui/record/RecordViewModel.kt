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
import kotlinx.coroutines.delay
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
        // A fresh device or emulator may have no cached fix yet. Keep
        // retrying while this screen is alive so the map can center
        // itself instead of sitting at world zoom until the user taps
        // the recenter button.
        viewModelScope.launch {
            while (_currentFix.value == null) {
                val fix = runCatching { locationProvider.currentLocation() }.getOrNull()
                if (fix != null) {
                    _currentFix.value = fix
                    break
                }
                delay(2_000)
            }
        }
    }

    fun refreshCurrentFix() {
        viewModelScope.launch {
            // Keep the last good fix when a refresh comes back empty.
            val fix = runCatching { locationProvider.currentLocation() }.getOrNull()
            if (fix != null) _currentFix.value = fix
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
