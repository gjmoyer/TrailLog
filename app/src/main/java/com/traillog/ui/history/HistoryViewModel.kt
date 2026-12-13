package com.traillog.ui.history

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.traillog.core.domain.format.Formatters
import com.traillog.core.domain.model.ActivityStatus
import com.traillog.core.domain.model.GeoPoint
import com.traillog.core.domain.repository.ActivityRepository
import com.traillog.core.domain.repository.HealthPort
import com.traillog.core.domain.repository.SettingsRepository
import com.traillog.recording.RecordingManager
import com.traillog.recording.RecordingStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HistoryViewModel(
    private val activityRepository: ActivityRepository,
    private val recordingManager: RecordingManager,
    private val settingsRepository: SettingsRepository,
    private val healthPort: HealthPort,
    private val appContext: android.content.Context
) : ViewModel() {

    private val loadError = MutableStateFlow<String?>(null)
    private val refreshKey = MutableStateFlow(0)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val activitiesFlow = refreshKey.flatMapLatest {
        activityRepository.observeActivities()
            .catch { error ->
                loadError.value =
                    "Could not load activities. ${error.message ?: "Unknown error"}"
                emit(emptyList())
            }
    }

    val uiState: StateFlow<HistoryUiState> = combine(
        activitiesFlow,
        settingsRepository.settings,
        recordingManager.state,
        loadError
    ) { activities, settings, recording, error ->
        HistoryUiState(
            loading = false,
            activities = activities,
            settings = settings,
            recording = recording,
            error = error
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState())

    fun retry() {
        loadError.value = null
        refreshKey.value += 1
    }

    private val sparklineFlows = mutableMapOf<Long, MutableStateFlow<List<GeoPoint>>>()

    /**
     * Per-activity sparkline loaded on first use, so scrolling a long
     * history does not query every track up front. Flows are cached for
     * the life of this view model.
     */
    fun sparklineFor(activityId: Long): StateFlow<List<GeoPoint>> {
        sparklineFlows[activityId]?.let { return it }
        val flow = MutableStateFlow<List<GeoPoint>>(emptyList())
        sparklineFlows[activityId] = flow
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { flow.value = activityRepository.getSparklinePoints(activityId) }
        }
        return flow
    }

    suspend fun prepareDelete(activityId: Long): DeletedActivity? {
        // Never delete the activity that is actively being recorded: the
        // recorder would keep writing to a row that no longer exists.
        if (recordingManager.state.value.activityId == activityId) return null
        val activity = activityRepository.getActivity(activityId) ?: return null
        val points = activityRepository.getTrackPoints(activityId)
        val photos = activityRepository.getPhotos(activityId)
        val checkpoints = activityRepository.getCheckpoints(activityId)
        activityRepository.deleteActivity(activityId)
        com.traillog.widget.WidgetStateStore.clearIfMatches(appContext, activityId)
        return DeletedActivity(activity, points, photos, checkpoints)
    }

    /**
     * Deletes the deleted activity's photo files. Called only after the
     * undo window expires, so an undo keeps working with files intact.
     */
    fun purgePhotoFiles(deleted: DeletedActivity) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            deleted.photos.forEach { photo ->
                runCatching { java.io.File(photo.filePath).delete() }
            }
            // The undo window has closed, so the Health Connect session
            // for the deleted activity goes too.
            runCatching { healthPort.deleteWorkout(deleted.activity.id) }
        }
    }

    fun restore(deleted: DeletedActivity) {
        viewModelScope.launch {
            val newId = activityRepository.insertActivity(deleted.activity.copy(id = 0L))
            activityRepository.appendTrackPoints(
                deleted.points.map { it.copy(id = 0L, activityId = newId) }
            )
            deleted.photos.forEach { photo ->
                activityRepository.addPhoto(photo.copy(id = 0L, activityId = newId))
            }
            deleted.checkpoints.forEach { checkpoint ->
                activityRepository.addCheckpoint(checkpoint.copy(id = 0L, activityId = newId))
            }
            // The widget shows the most recent activity, which is not
            // necessarily the one just restored.
            val latest = activityRepository.observeActivities().first()
                .maxByOrNull { it.startEpochMillis }
            if (latest != null) {
                val units = settingsRepository.settings.first().units
                com.traillog.widget.WidgetStateStore.recordLastActivity(
                    context = appContext,
                    activityId = latest.id,
                    title = latest.title,
                    typeLabel = latest.type.label,
                    distanceText = Formatters.formatDistance(latest.distanceMeters, units),
                    distanceMeters = latest.distanceMeters
                )
            }
            com.traillog.widget.WidgetStateStore.refresh(appContext)
        }
    }
}
