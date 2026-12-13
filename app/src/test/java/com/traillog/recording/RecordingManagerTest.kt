package com.traillog.recording

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.traillog.core.domain.model.ActivityStatus
import com.traillog.core.domain.model.ActivityType
import com.traillog.core.domain.model.GeoPoint
import com.traillog.core.domain.settings.AppSettings
import com.traillog.fakes.FakeActivityRepository
import com.traillog.fakes.FakeLocationProvider
import com.traillog.fakes.FakeSettingsRepository
import com.traillog.fakes.FakeSyncScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.koin.core.context.stopKoin
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecordingManagerTest {

    private lateinit var repository: FakeActivityRepository
    private lateinit var settings: FakeSettingsRepository
    private lateinit var locations: FakeLocationProvider
    private lateinit var scheduler: FakeSyncScheduler
    private lateinit var manager: RecordingManager
    private var nowMillis = 1_000_000L

    @Before
    fun setUp() {
        repository = FakeActivityRepository()
        settings = FakeSettingsRepository(AppSettings(simulatorEnabled = false))
        locations = FakeLocationProvider()
        scheduler = FakeSyncScheduler()
        val context = ApplicationProvider.getApplicationContext<Context>()
        manager = RecordingManager(
            appContext = context,
            locationProvider = locations,
            activityRepository = repository,
            settingsRepository = settings,
            syncScheduler = scheduler,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            clockMillis = { nowMillis }
        )
    }

    @After
    fun tearDown() {
        // Robolectric recreates the Application per test; its onCreate
        // starts Koin in the static global context.
        runCatching { stopKoin() }
    }

    private fun point(lat: Double, atMillis: Long) = GeoPoint(
        latitude = lat,
        longitude = -105.2700,
        altitudeMeters = 1600.0,
        accuracyMeters = 10f,
        recordedAtEpochMillis = atMillis
    )

    @Test
    fun startCreatesActivityAndSecondStartReturnsSameId() = runTest {
        val first = manager.start(ActivityType.RUN)
        assertTrue(first > 0)
        assertEquals(1, repository.countActivities())
        assertEquals(RecordingStatus.RECORDING, manager.state.value.status)
        assertEquals(first, manager.state.value.activityId)

        val second = manager.start(ActivityType.HIKE)
        assertEquals(first, second)
        assertEquals(1, repository.countActivities())
        assertEquals(ActivityType.RUN, manager.state.value.activityType)
    }

    @Test
    fun emittedPointsFlowIntoStateAndFinishPersistsStats() = runTest {
        val id = manager.start(ActivityType.RIDE)
        locations.updates.emit(point(40.0000, 1_000))
        locations.updates.emit(point(40.0010, 11_000))
        locations.updates.emit(point(40.0020, 21_000))
        assertEquals(3, manager.state.value.points.size)
        assertTrue(manager.state.value.distanceMeters > 200.0)

        val finishedId = manager.finish()
        assertEquals(id, finishedId)
        val stored = repository.getActivity(id)
        assertNotNull(stored)
        assertEquals(ActivityStatus.COMPLETED, stored!!.status)
        assertTrue(stored.distanceMeters > 200.0)
        assertNotNull(stored.endEpochMillis)
        assertEquals(3, repository.getTrackPoints(id).size)
        assertEquals(listOf(id), scheduler.processingIds)
        assertEquals(RecordingStatus.IDLE, manager.state.value.status)
        assertEquals(id, manager.consumeFinishedId())
        assertNull(manager.consumeFinishedId())
    }

    @Test
    fun finishWhenIdleAndDoubleFinishReturnNull() = runTest {
        assertNull(manager.finish())
        manager.start(ActivityType.WALK)
        assertNotNull(manager.finish())
        assertNull(manager.finish())
    }

    @Test
    fun pauseFreezesCollectionAndResumeReanchorsAfterJump() = runTest {
        manager.start(ActivityType.RUN)
        locations.updates.emit(point(40.0000, 1_000))
        locations.updates.emit(point(40.0010, 11_000))
        manager.pause()
        assertEquals(RecordingStatus.PAUSED, manager.state.value.status)

        // A jump across the pause must not add phantom distance.
        manager.resume()
        locations.updates.emit(point(40.0500, 31_000))
        locations.updates.emit(point(40.0510, 41_000))
        val state = manager.state.value
        assertEquals(4, state.points.size)
        assertTrue(
            "distance ${state.distanceMeters} picked up the pause jump",
            state.distanceMeters < 500.0
        )
    }

    @Test
    fun longGapWhileRecordingAddsNoLiveDistance() = runTest {
        manager.start(ActivityType.RUN)
        locations.updates.emit(point(40.0000, 1_000))
        locations.updates.emit(point(40.0010, 11_000))
        val before = manager.state.value.distanceMeters
        assertTrue(before > 100.0)

        // A 600 s GPS outage while still recording: the far-away fix is a
        // new anchor, not movement, matching TrackMath's saved stats.
        locations.updates.emit(point(40.0100, 611_000))
        assertEquals(before, manager.state.value.distanceMeters, 0.001)

        locations.updates.emit(point(40.0110, 621_000))
        assertTrue(manager.state.value.distanceMeters > before)
    }

    @Test
    fun pausedTimeIsExcludedFromPersistedElapsed() = runTest {
        val id = manager.start(ActivityType.RUN)
        nowMillis += 1_200
        manager.pause()
        nowMillis += 2_200
        manager.finish()
        val stored = repository.getActivity(id)!!
        assertEquals(
            "elapsed ${stored.elapsedSeconds} should exclude the 2.2 s pause",
            1L,
            stored.elapsedSeconds
        )
    }

    @Test
    fun discardDeletesActivityAndPhotoFiles() = runTest {
        val id = manager.start(ActivityType.HIKE)
        locations.updates.emit(point(40.0000, 1_000))
        val photoFile = File.createTempFile("traillog-test", ".jpg")
        assertTrue(photoFile.exists())
        val photoResult = manager.addPhoto(photoFile.absolutePath)
        assertTrue(photoResult.isSuccess)

        manager.discard()
        assertEquals(0, repository.countActivities())
        assertNull(repository.getActivity(id))
        assertFalse(photoFile.exists())
        assertEquals(RecordingStatus.IDLE, manager.state.value.status)
        assertNull(manager.state.value.activityId)
    }

    @Test
    fun addPhotoFailsWhenIdleAndUsesLastPointWhenRecording() = runTest {
        assertTrue(manager.addPhoto("/tmp/none.jpg").isFailure)

        val id = manager.start(ActivityType.RIDE)
        locations.updates.emit(point(40.0010, 5_000))
        assertTrue(manager.addPhoto("/tmp/ride.jpg").isSuccess)
        val photos = repository.getPhotos(id)
        assertEquals(1, photos.size)
        assertEquals("/tmp/ride.jpg", photos[0].filePath)
        assertEquals(40.0010, photos[0].latitude!!, 0.0)
    }

    @Test
    fun failedFlushIsRetriedAtFinish() = runTest {
        val id = manager.start(ActivityType.RUN)
        repository.failAppendTimes = 1
        repeat(8) { index -> locations.updates.emit(point(40.0000 + index * 0.0005, 1_000L + index * 2_000)) }
        // The batch flush at 8 points failed; nothing persisted yet.
        assertEquals(0, repository.getTrackPoints(id).size)
        manager.finish()
        assertEquals(8, repository.getTrackPoints(id).size)
    }

    @Test
    fun locationFlowFailureSetsLocationLost() = runTest {
        locations.updatesError = IllegalStateException("GPS unavailable")
        manager.start(ActivityType.RUN)
        assertTrue(manager.state.value.locationLost)
        // Finishing must still work without any points.
        assertNotNull(manager.finish())
    }

    @Test
    fun simulatorModeProducesPointsWithoutProviderFlow() = runTest {
        settings.settingsFlow.value = AppSettings(simulatorEnabled = true)
        manager.start(ActivityType.RIDE)
        val state = manager.state.value
        assertTrue(state.simulatorActive)
        assertTrue("expected simulator anchor point", state.points.isNotEmpty())
    }
}
