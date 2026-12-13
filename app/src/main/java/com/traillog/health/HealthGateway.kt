package com.traillog.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.ActivityType
import com.traillog.core.domain.repository.HealthPort
import java.time.Instant
import java.time.ZoneId

/**
 * Health Connect gateway. Every entry point degrades gracefully when Health
 * Connect is unavailable or permission has not been granted, so the rest of
 * the app never depends on it.
 */
class HealthGateway(
    private val appContext: Context
) : HealthPort {

    override suspend fun isAvailable(): Boolean = clientOrNull() != null

    override suspend fun hasWorkoutPermissions(): Boolean = runCatching {
        val client = clientOrNull() ?: return false
        val granted = client.permissionController.getGrantedPermissions()
        REQUIRED_PERMISSIONS.all { permission -> permission in granted }
    }.getOrDefault(false)

    private suspend fun hasWritePermission(): Boolean = runCatching {
        val client = clientOrNull() ?: return false
        val granted = client.permissionController.getGrantedPermissions()
        HealthPermission.getWritePermission(ExerciseSessionRecord::class) in granted
    }.getOrDefault(false)

    private suspend fun hasReadStepsPermission(): Boolean = runCatching {
        val client = clientOrNull() ?: return false
        val granted = client.permissionController.getGrantedPermissions()
        HealthPermission.getReadPermission(StepsRecord::class) in granted
    }.getOrDefault(false)

    override suspend fun writeWorkout(activity: Activity): Boolean {
        val client = clientOrNull() ?: return false
        val endEpochMillis = activity.endEpochMillis ?: return false
        if (!hasWritePermission()) return false
        val record = ExerciseSessionRecord(
            startTime = Instant.ofEpochMilli(activity.startEpochMillis),
            startZoneOffset = ZoneId.systemDefault().rules.getOffset(Instant.ofEpochMilli(activity.startEpochMillis)),
            endTime = Instant.ofEpochMilli(endEpochMillis),
            endZoneOffset = ZoneId.systemDefault().rules.getOffset(Instant.ofEpochMilli(endEpochMillis)),
            metadata = Metadata.manualEntryWithId(clientRecordId(activity.id)),
            exerciseType = when (activity.type) {
                ActivityType.HIKE -> ExerciseSessionRecord.EXERCISE_TYPE_HIKING
                ActivityType.RUN -> ExerciseSessionRecord.EXERCISE_TYPE_RUNNING
                ActivityType.RIDE -> ExerciseSessionRecord.EXERCISE_TYPE_BIKING
                ActivityType.WALK -> ExerciseSessionRecord.EXERCISE_TYPE_WALKING
            },
            title = activity.title,
            notes = activity.placeName
        )
        return runCatching {
            client.insertRecords(listOf(record))
            true
        }.getOrDefault(false)
    }

    override suspend fun deleteWorkout(activityId: Long): Boolean {
        val client = clientOrNull() ?: return false
        if (!hasWritePermission()) return false
        return runCatching {
            client.deleteRecords(
                ExerciseSessionRecord::class,
                listOf(clientRecordId(activityId)),
                emptyList()
            )
            true
        }.getOrDefault(false)
    }

    private fun clientRecordId(activityId: Long): String = "traillog-activity-$activityId"

    override suspend fun todaySteps(): Long? {
        val client = clientOrNull() ?: return null
        if (!hasReadStepsPermission()) return null
        val now = Instant.now()
        val startOfDay = now.atZone(ZoneId.systemDefault()).toLocalDate().atStartOfDay(ZoneId.systemDefault()).toInstant()
        val result = runCatching {
            client.aggregate(
                AggregateRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(startOfDay, now)
                )
            )
        }.getOrNull() ?: return null
        return runCatching { result[StepsRecord.COUNT_TOTAL] }.getOrNull()
    }

    /** Permissions the settings screen should request for workout write and step read. */
    fun requiredPermissions(): Set<String> = REQUIRED_PERMISSIONS

    suspend fun grantedPermissions(): Set<String> {
        val client = clientOrNull() ?: return emptySet()
        return runCatching { client.permissionController.getGrantedPermissions() }
            .getOrDefault(emptySet())
    }

    fun createPermissionClient(): HealthConnectClient? = clientOrNull()

    private fun clientOrNull(): HealthConnectClient? = runCatching {
        HealthConnectClient.getOrCreate(appContext)
    }.getOrNull()

    companion object {
        val REQUIRED_PERMISSIONS: Set<String> = setOf(
            HealthPermission.getWritePermission(ExerciseSessionRecord::class),
            HealthPermission.getReadPermission(StepsRecord::class)
        )
    }
}
