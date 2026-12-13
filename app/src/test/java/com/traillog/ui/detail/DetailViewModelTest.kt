package com.traillog.ui.detail

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.ActivityPhoto
import com.traillog.core.domain.model.ActivityStatus
import com.traillog.core.domain.model.ActivityType
import com.traillog.core.domain.model.GeoPoint
import com.traillog.core.domain.model.TrackPoint
import com.traillog.core.domain.model.Weather
import com.traillog.core.domain.settings.AppSettings
import com.traillog.fakes.FakeActivityRepository
import com.traillog.fakes.FakeHealthPort
import com.traillog.fakes.FakeLocationProvider
import com.traillog.fakes.FakeSettingsRepository
import com.traillog.fakes.FakeSyncScheduler
import com.traillog.fakes.FakeWeatherRepository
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
class DetailViewModelTest {

    private lateinit var repository: FakeActivityRepository
    private lateinit var settings: FakeSettingsRepository
    private lateinit var weather: FakeWeatherRepository
    private lateinit var manager: RecordingManager
    private lateinit var context: Context

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        repository = FakeActivityRepository()
        settings = FakeSettingsRepository(AppSettings())
        weather = FakeWeatherRepository()
        context = ApplicationProvider.getApplicationContext()
        manager = RecordingManager(
            appContext = context,
            locationProvider = FakeLocationProvider(),
            activityRepository = repository,
            settingsRepository = settings,
            syncScheduler = FakeSyncScheduler(),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        runCatching { stopKoin() }
    }

    private fun viewModelFor(id: Long) = DetailViewModel(
        savedStateHandle = SavedStateHandle(mapOf("activityId" to id)),
        activityRepository = repository,
        weatherRepository = weather,
        settingsRepository = settings,
        recordingManager = manager,
        healthPort = FakeHealthPort(),
        appContext = context
    )

    private suspend fun insertActivity(title: String = "Ride Dec 12, 19:03"): Long {
        val id = repository.insertActivity(
            Activity(
                type = ActivityType.RIDE,
                title = title,
                startEpochMillis = 1_000,
                endEpochMillis = 61_000,
                distanceMeters = 5_000.0,
                elapsedSeconds = 900,
                status = ActivityStatus.COMPLETED
            )
        )
        repository.appendTrackPoints(
            listOf(
                TrackPoint(id, GeoPoint(40.0, -105.0, 1600.0, 10f, 1_000), 0.0),
                TrackPoint(id, GeoPoint(40.001, -105.0, 1600.0, 10f, 11_000), 111.0)
            )
        )
        return id
    }

    @Test
    fun loadsActivityPointsAndWeather() = runTest {
        val id = insertActivity()
        val viewModel = viewModelFor(id)
        val state = withTimeout(5_000) { viewModel.uiState.first { !it.loading } }
        assertEquals("Ride Dec 12, 19:03", state.activity?.title)
        assertEquals(2, state.points.size)
        assertTrue(state.weather is WeatherUiState.Ready)
        assertEquals(1, weather.calls)
    }

    @Test
    fun renameTrimsAndPersistsTitle() = runTest {
        val id = insertActivity()
        val viewModel = viewModelFor(id)
        withTimeout(5_000) { viewModel.uiState.first { !it.loading } }
        viewModel.rename("  Evening Loop  ")
        withTimeout(5_000) { viewModel.uiState.first { it.activity?.title == "Evening Loop" } }
        assertEquals("Evening Loop", repository.getActivity(id)?.title)
    }

    @Test
    fun blankRenameIsNoOp() = runTest {
        val id = insertActivity()
        val viewModel = viewModelFor(id)
        withTimeout(5_000) { viewModel.uiState.first { !it.loading } }
        viewModel.rename("   ")
        viewModel.rename("Ride Dec 12, 19:03")
        assertEquals("Ride Dec 12, 19:03", repository.getActivity(id)?.title)
    }

    @Test
    fun deleteRemovesActivityPhotoFilesAndInvokesCallback() = runTest {
        val id = insertActivity()
        val photoFile = File.createTempFile("traillog-detail", ".jpg")
        repository.addPhoto(
            ActivityPhoto(activityId = id, filePath = photoFile.absolutePath, capturedAtEpochMillis = 5_000)
        )
        val viewModel = viewModelFor(id)
        withTimeout(5_000) { viewModel.uiState.first { !it.loading } }

        var callbackRan = false
        viewModel.delete { callbackRan = true }
        val deadline = System.currentTimeMillis() + 3_000
        while (!callbackRan && System.currentTimeMillis() < deadline) {
            Thread.sleep(50)
        }
        assertTrue(callbackRan)
        assertNull(repository.getActivity(id))
        assertFalse(photoFile.exists())
    }

    @Test
    fun weatherFailureShowsFailedState() = runTest {
        weather.result = Result.failure(IllegalStateException("offline"))
        val id = insertActivity()
        val viewModel = viewModelFor(id)
        val state = withTimeout(5_000) {
            viewModel.uiState.first { it.weather is WeatherUiState.Failed }
        }
        assertTrue((state.weather as WeatherUiState.Failed).message.contains("unavailable"))
    }

    @Test
    fun activityWithoutPointsSkipsWeatherCall() = runTest {
        val id = repository.insertActivity(
            Activity(
                type = ActivityType.WALK,
                title = "Fresh walk",
                startEpochMillis = 1_000,
                status = ActivityStatus.IN_PROGRESS
            )
        )
        val viewModel = viewModelFor(id)
        val state = withTimeout(5_000) { viewModel.uiState.first { !it.loading } }
        assertTrue(state.weather is WeatherUiState.Failed)
        assertEquals(0, weather.calls)
    }

    @Test
    fun missingActivityStopsLoading() = runTest {
        val viewModel = viewModelFor(999)
        val state = withTimeout(5_000) { viewModel.uiState.first { !it.loading } }
        assertNull(state.activity)
    }

    @Test
    fun readyWeatherCarriesRepositoryValue() = runTest {
        weather.result = Result.success(
            Weather(activityId = 0, temperatureCelsius = 18.5, fetchedAtEpochMillis = 42)
        )
        val id = insertActivity()
        val viewModel = viewModelFor(id)
        val state = withTimeout(5_000) {
            viewModel.uiState.first { it.weather is WeatherUiState.Ready }
        }
        assertEquals(18.5, (state.weather as WeatherUiState.Ready).weather.temperatureCelsius!!, 0.0)
    }
}
