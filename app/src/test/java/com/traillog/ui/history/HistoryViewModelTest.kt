package com.traillog.ui.history

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.ActivityPhoto
import com.traillog.core.domain.model.ActivityStatus
import com.traillog.core.domain.model.ActivityType
import com.traillog.core.domain.model.Checkpoint
import com.traillog.core.domain.model.GeoPoint
import com.traillog.core.domain.model.TrackPoint
import com.traillog.core.domain.settings.AppSettings
import com.traillog.fakes.FakeActivityRepository
import com.traillog.fakes.FakeHealthPort
import com.traillog.fakes.FakeLocationProvider
import com.traillog.fakes.FakeSettingsRepository
import com.traillog.fakes.FakeSyncScheduler
import com.traillog.recording.RecordingManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HistoryViewModelTest {

    private lateinit var repository: FakeActivityRepository
    private lateinit var settings: FakeSettingsRepository
    private lateinit var manager: RecordingManager
    private lateinit var context: Context
    private lateinit var viewModel: HistoryViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        repository = FakeActivityRepository()
        settings = FakeSettingsRepository(AppSettings())
        context = ApplicationProvider.getApplicationContext()
        manager = RecordingManager(
            appContext = context,
            locationProvider = FakeLocationProvider(),
            activityRepository = repository,
            settingsRepository = settings,
            syncScheduler = FakeSyncScheduler(),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )
        viewModel = HistoryViewModel(repository, manager, settings, FakeHealthPort(), context)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        runCatching { stopKoin() }
    }

    private fun activity(title: String = "Morning Run", type: ActivityType = ActivityType.RUN) = Activity(
        type = type,
        title = title,
        startEpochMillis = 1_000,
        endEpochMillis = 61_000,
        distanceMeters = 1_000.0,
        elapsedSeconds = 300,
        status = ActivityStatus.COMPLETED
    )

    private fun trackPoint(activityId: Long, atMillis: Long) = TrackPoint(
        activityId = activityId,
        point = GeoPoint(40.0, -105.0, 1600.0, 10f, atMillis),
        distanceFromStartMeters = 0.0
    )

    @Test
    fun uiStateShowsActivitiesAndSettings() = runTest {
        val id = repository.insertActivity(activity())
        val state = withTimeout(5_000) {
            viewModel.uiState.first { !it.loading && it.activities.any { a -> a.id == id } }
        }
        assertEquals(listOf(id), state.activities.map { it.id })
        assertNull(state.error)
    }

    @Test
    fun prepareDeleteRefusesLiveRecording() = runTest {
        val id = manager.start(ActivityType.RUN)
        val deleted = viewModel.prepareDelete(id)
        assertNull(deleted)
        assertNotNull(repository.getActivity(id))
    }

    @Test
    fun prepareDeleteAndRestoreRoundTrip() = runTest {
        val id = repository.insertActivity(activity())
        repository.appendTrackPoints(listOf(trackPoint(id, 1_000), trackPoint(id, 2_000)))
        repository.addPhoto(ActivityPhoto(activityId = id, filePath = "/tmp/p1.jpg", capturedAtEpochMillis = 1_500))
        repository.addCheckpoint(Checkpoint(activityId = id, name = "Summit", capturedAtEpochMillis = 1_800))

        val deleted = viewModel.prepareDelete(id)
        assertNotNull(deleted)
        assertEquals(id, deleted!!.activity.id)
        assertEquals(2, deleted.points.size)
        assertEquals(1, deleted.photos.size)
        assertEquals(1, deleted.checkpoints.size)
        assertNull(repository.getActivity(id))

        viewModel.restore(deleted)
        val restored = withTimeout(5_000) {
            repository.observeActivities().first { list ->
                list.singleOrNull()?.title == "Morning Run"
            }
        }
        val newId = restored.single().id
        assertEquals(2, repository.getTrackPoints(newId).size)
        assertEquals(1, repository.getPhotos(newId).size)
        assertEquals("Summit", repository.getCheckpoints(newId).single().name)
    }

    @Test
    fun loadErrorIsSurfacedAndRetryRecovers() = runTest {
        repository.throwOnObserve = IllegalStateException("db gone")
        val errorState = withTimeout(5_000) { viewModel.uiState.first { it.error != null } }
        assertTrue(errorState.error!!.contains("db gone"))

        repository.throwOnObserve = null
        val id = repository.insertActivity(activity())
        viewModel.retry()
        val recovered = withTimeout(5_000) {
            viewModel.uiState.first { it.error == null && it.activities.any { a -> a.id == id } }
        }
        assertEquals(listOf(id), recovered.activities.map { it.id })
    }

    @Test
    fun purgePhotoFilesDeletesFilesAfterUndoWindow() = runTest {
        val file = File.createTempFile("traillog-purge", ".jpg")
        val deleted = DeletedActivity(
            activity = activity().copy(id = 42),
            points = emptyList(),
            photos = listOf(
                ActivityPhoto(activityId = 42, filePath = file.absolutePath, capturedAtEpochMillis = 1)
            ),
            checkpoints = emptyList()
        )
        viewModel.purgePhotoFiles(deleted)
        val deadline = System.currentTimeMillis() + 3_000
        while (file.exists() && System.currentTimeMillis() < deadline) {
            Thread.sleep(50)
        }
        assertFalse(file.exists())
    }
}
