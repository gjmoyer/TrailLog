package com.traillog.ui.capture

import androidx.lifecycle.ViewModel
import com.traillog.recording.RecordingManager

class CaptureViewModel(
    private val recordingManager: RecordingManager
) : ViewModel() {
    val recordingState = recordingManager.state

    suspend fun addPhoto(path: String): Result<Unit> = recordingManager.addPhoto(path)

    suspend fun addCheckpoint(code: String): Result<Unit> = recordingManager.addCheckpoint(code)
}
