package com.traillog.ui.history

import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.ActivityPhoto
import com.traillog.core.domain.model.Checkpoint
import com.traillog.core.domain.model.TrackPoint

data class DeletedActivity(
    val activity: Activity,
    val points: List<TrackPoint>,
    val photos: List<ActivityPhoto>,
    val checkpoints: List<Checkpoint>
)
