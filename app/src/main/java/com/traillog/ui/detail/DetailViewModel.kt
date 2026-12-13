package com.traillog.ui.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.traillog.core.domain.model.ActivityStatus
import com.traillog.core.domain.repository.ActivityRepository
import com.traillog.core.domain.repository.HealthPort
import com.traillog.core.domain.repository.SettingsRepository
import com.traillog.core.domain.repository.WeatherRepository
import com.traillog.recording.RecordingManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DetailViewModel(
    savedStateHandle: SavedStateHandle,
    private val activityRepository: ActivityRepository,
    private val weatherRepository: WeatherRepository,
    settingsRepository: SettingsRepository,
    recordingManager: com.traillog.recording.RecordingManager,
    private val healthPort: HealthPort,
    private val appContext: android.content.Context
) : ViewModel() {

    private val activityId: Long = savedStateHandle.get<Long>("activityId") ?: 0L

    private val _uiState = MutableStateFlow(DetailUiState())
    val uiState: StateFlow<DetailUiState> = _uiState

    init {
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                _uiState.value = _uiState.value.copy(settings = settings)
            }
        }
        viewModelScope.launch {
            // Keep the activity field fresh when background processing
            // updates it (place name, weather-driven changes).
            activityRepository.observeActivities()
                .catch { emit(emptyList()) }
                .collect { activities ->
                    val updated = activities.firstOrNull { it.id == activityId }
                    if (updated != null && _uiState.value.activity != updated) {
                        _uiState.value = _uiState.value.copy(activity = updated)
                    }
                }
        }
        viewModelScope.launch {
            recordingManager.state.collect { recording ->
                val live = recording.activityId == activityId &&
                    recording.status != com.traillog.recording.RecordingStatus.IDLE
                if (_uiState.value.isLiveRecording != live) {
                    _uiState.value = _uiState.value.copy(isLiveRecording = live)
                }
            }
        }
        load()
    }

    fun reload() {
        _uiState.value = _uiState.value.copy(
            loading = true,
            weather = WeatherUiState.Loading,
            reloadToken = _uiState.value.reloadToken + 1
        )
        load()
    }

    fun rename(newTitle: String) {
        viewModelScope.launch {
            // Re-read so a concurrent background update (place name from
            // processing) is not reverted by this stale snapshot.
            val current = activityRepository.getActivity(activityId)
                ?: _uiState.value.activity ?: return@launch
            val cleaned = newTitle.trim().take(120)
            if (cleaned.isEmpty() || cleaned == current.title) return@launch
            activityRepository.updateActivity(current.copy(title = cleaned))
            com.traillog.widget.WidgetStateStore.updateTitleIfMatches(
                appContext, activityId, cleaned
            )
            com.traillog.widget.WidgetStateStore.refresh(appContext)
        }
    }

    fun delete(onDeleted: () -> Unit) {
        viewModelScope.launch {
            val photos = activityRepository.getPhotos(activityId)
            runCatching { healthPort.deleteWorkout(activityId) }
            activityRepository.deleteActivity(activityId)
            com.traillog.widget.WidgetStateStore.clearIfMatches(appContext, activityId)
            withContext(Dispatchers.IO) {
                photos.forEach { photo ->
                    runCatching { java.io.File(photo.filePath).delete() }
                }
            }
            onDeleted()
        }
    }

    private var loadJob: Job? = null

    private fun load() {
        // A slower earlier load must not overwrite a newer reload.
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val activity = activityRepository.getActivity(activityId)
            if (activity == null) {
                _uiState.value = _uiState.value.copy(loading = false, activity = null)
                return@launch
            }
            val points = activityRepository.getTrackPoints(activityId)
            val photos = activityRepository.getPhotos(activityId)
            val checkpoints = activityRepository.getCheckpoints(activityId)
            _uiState.value = _uiState.value.copy(
                loading = false,
                activity = activity,
                points = points,
                photos = photos,
                checkpoints = checkpoints
            )
            val firstPoint = points.firstOrNull()?.point
            if (firstPoint == null) {
                _uiState.value = _uiState.value.copy(
                    weather = WeatherUiState.Failed("This activity has no track points yet.")
                )
                return@launch
            }
            val result = weatherRepository.weatherFor(activity, firstPoint)
            _uiState.value = _uiState.value.copy(
                weather = result.fold(
                    onSuccess = { WeatherUiState.Ready(it) },
                    onFailure = {
                        WeatherUiState.Failed(
                            "Weather is unavailable right now. Check your connection, then reopen the activity to retry."
                        )
                    }
                )
            )
        }
    }
}
