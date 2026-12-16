package com.traillog.ui.history

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.ActivityStatus
import com.traillog.core.domain.model.ActivityType
import com.traillog.core.domain.repository.ActivityRepository
import com.traillog.core.domain.repository.SettingsRepository
import com.traillog.core.domain.settings.AppSettings
import com.traillog.core.domain.settings.ThemeMode
import com.traillog.fakes.FakeActivityRepository
import com.traillog.fakes.FakeHealthPort
import com.traillog.fakes.FakeLocationProvider
import com.traillog.fakes.FakeSettingsRepository
import com.traillog.fakes.FakeSyncScheduler
import com.traillog.recording.RecordingManager
import com.traillog.ui.theme.TrailLogTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module

@RunWith(AndroidJUnit4::class)
class HistoryScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var repository: FakeActivityRepository

    @Before
    fun setUp() {
        runCatching { stopKoin() }
        repository = FakeActivityRepository()
        val settings = FakeSettingsRepository(AppSettings())
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val manager = RecordingManager(
            appContext = context,
            locationProvider = FakeLocationProvider(),
            activityRepository = repository,
            settingsRepository = settings,
            syncScheduler = FakeSyncScheduler(),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )
        startKoin {
            modules(
                module {
                    single<ActivityRepository> { repository }
                    single<SettingsRepository> { settings }
                    single<RecordingManager> { manager }
                    viewModel { HistoryViewModel(repository, manager, settings, FakeHealthPort(), context) }
                }
            )
        }
    }

    @After
    fun tearDown() {
        runCatching { stopKoin() }
    }

    private fun seed(title: String, type: ActivityType, distanceMeters: Double) {
        runBlocking {
            repository.insertActivity(
                Activity(
                    type = type,
                    title = title,
                    startEpochMillis = System.currentTimeMillis(),
                    endEpochMillis = System.currentTimeMillis() + 600_000,
                    distanceMeters = distanceMeters,
                    elapsedSeconds = 600,
                    status = ActivityStatus.COMPLETED
                )
            )
        }
    }

    private fun showHistory(onRecord: () -> Unit = {}) {
        composeRule.setContent {
            TrailLogTheme(themeMode = ThemeMode.SYSTEM, dynamicColor = false) {
                HistoryScreen(
                    onOpenActivity = {},
                    onOpenRecord = onRecord
                )
            }
        }
    }

    @Test
    fun chipsShowOnlyTypesWithActivities() {
        seed("Evening Loop", ActivityType.RIDE, 5_000.0)
        seed("Boulder Creek Path", ActivityType.HIKE, 2_000.0)
        showHistory()

        composeRule.onNodeWithText("Evening Loop").assertExists()
        composeRule.onNodeWithText("Boulder Creek Path").assertExists()
        composeRule.onNodeWithText("Ride").assertExists()
        composeRule.onNodeWithText("Hike").assertExists()
        composeRule.onNodeWithText("Walk").assertDoesNotExist()
        composeRule.onNodeWithText("Run").assertDoesNotExist()
        // Monthly total covers both kinds: 5 km + 2 km.
        composeRule.onNodeWithText("7.00 km").assertExists()
    }

    @Test
    fun selectingChipFiltersListAndMonthlyTotal() {
        seed("Evening Loop", ActivityType.RIDE, 5_000.0)
        seed("Boulder Creek Path", ActivityType.HIKE, 2_000.0)
        showHistory()

        composeRule.onNodeWithText("Ride").performClick()

        composeRule.onNodeWithText("Evening Loop").assertExists()
        composeRule.onNodeWithText("Boulder Creek Path").assertDoesNotExist()
        composeRule.onNodeWithText("5.00 km").assertExists()
        composeRule.onNodeWithText("7.00 km").assertDoesNotExist()
    }

    @Test
    fun singleActivityShowsNoChips() {
        seed("Only Walk", ActivityType.WALK, 1_500.0)
        showHistory()

        composeRule.onNodeWithText("Only Walk").assertExists()
        composeRule.onNodeWithText("All").assertDoesNotExist()
        composeRule.onNodeWithText("Walk").assertDoesNotExist()
    }

    @Test
    fun searchCombinesWithTypeAndCanBeCleared() {
        seed("Creek Run", ActivityType.RUN, 4_000.0)
        seed("Creek Path", ActivityType.WALK, 1_500.0)
        seed("Lake Loop", ActivityType.WALK, 2_000.0)
        showHistory()

        composeRule.onNodeWithText("Walk").performClick()
        composeRule.onNodeWithContentDescription("Search activities").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("creek")

        composeRule.onNodeWithText("Creek Path").assertExists()
        composeRule.onNodeWithText("Creek Run").assertDoesNotExist()
        composeRule.onNodeWithText("Lake Loop").assertDoesNotExist()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.onNodeWithText("Lake Loop").assertExists()
        composeRule.onNodeWithText("Creek Run").assertDoesNotExist()
        composeRule.onNodeWithText("3.50 km").assertExists()
    }

    @Test
    fun sortingByDistancePutsLongestFirstWithoutChangingTotal() {
        seed("Long climb", ActivityType.HIKE, 8_000.0)
        seed("Short walk", ActivityType.WALK, 1_000.0)
        showHistory()

        composeRule.onNodeWithContentDescription("Sort activities").performClick()
        composeRule.onNodeWithText("Distance").performClick()
        composeRule.waitForIdle()
        val first = composeRule.onNodeWithText("Long climb").fetchSemanticsNode().boundsInRoot
        val second = composeRule.onNodeWithText("Short walk").fetchSemanticsNode().boundsInRoot
        assertTrue(first.top < second.top || (first.top == second.top && first.left < second.left))
        composeRule.onNodeWithText("9.00 km").assertExists()
    }

    @Test
    fun emptyHistoryOpensRecorder() {
        var opened = false
        showHistory { opened = true }
        composeRule.onNodeWithText("Start recording").performClick()
        composeRule.runOnIdle { assertTrue(opened) }
    }
}
