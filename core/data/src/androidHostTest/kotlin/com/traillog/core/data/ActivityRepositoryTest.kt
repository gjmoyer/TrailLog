package com.traillog.core.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.traillog.core.data.db.TrailLog
import com.traillog.core.data.repository.ActivityRepositoryImpl
import com.traillog.core.domain.model.Activity
import com.traillog.core.domain.model.ActivityStatus
import com.traillog.core.domain.model.ActivityType
import com.traillog.core.domain.model.GeoPoint
import com.traillog.core.domain.model.TrackPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ActivityRepositoryTest {

    private lateinit var driver: JdbcSqliteDriver
    private lateinit var repository: ActivityRepositoryImpl

    @BeforeTest
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        TrailLog.Schema.create(driver)
        repository = ActivityRepositoryImpl(TrailLog(driver))
    }

    @AfterTest
    fun tearDown() {
        driver.close()
    }

    private fun activity(title: String = "Morning Run") = Activity(
        id = 0,
        type = ActivityType.RUN,
        title = title,
        startEpochMillis = 1_000,
        endEpochMillis = 61_000,
        distanceMeters = 1_000.0,
        elevationGainMeters = 10.0,
        elapsedSeconds = 300,
        placeName = "Boulder",
        status = ActivityStatus.COMPLETED,
    )

    private fun trackPoint(activityId: Long, atMillis: Long, lat: Double = 40.0) = TrackPoint(
        activityId = activityId,
        point = GeoPoint(
            latitude = lat,
            longitude = -105.0,
            altitudeMeters = 1_600.0,
            recordedAtEpochMillis = atMillis
        ),
        distanceFromStartMeters = 0.0
    )

    @Test
    fun insertWithPointsRoundTripsAndOrdersByTime() = runTest {
        val points = listOf(trackPoint(0, 3_000, 40.003), trackPoint(0, 1_000, 40.001), trackPoint(0, 2_000, 40.002))
        val id = repository.insertActivityWithPoints(activity(), points)
        assertTrue(id > 0)

        val stored = repository.getActivity(id)
        assertNotNull(stored)
        assertEquals("Morning Run", stored.title)
        assertEquals(ActivityType.RUN, stored.type)
        assertEquals(1_000.0, stored.distanceMeters)
        assertEquals("Boulder", stored.placeName)

        val loaded = repository.getTrackPoints(id)
        assertEquals(listOf(1_000L, 2_000L, 3_000L), loaded.map { it.point.recordedAtEpochMillis })
        assertEquals(listOf(40.001, 40.002, 40.003), loaded.map { it.point.latitude })
        assertEquals(1, repository.countActivities())
    }

    @Test
    fun missingActivityReturnsNull() = runTest {
        assertNull(repository.getActivity(999))
        assertEquals(0, repository.countActivities())
    }

    @Test
    fun appendTrackPointsPreservesOrderAcrossBatches() = runTest {
        val id = repository.insertActivity(activity())
        repository.appendTrackPoints(listOf(trackPoint(id, 2_000, 40.002)))
        repository.appendTrackPoints(listOf(trackPoint(id, 1_000, 40.001), trackPoint(id, 3_000, 40.003)))
        val loaded = repository.getTrackPoints(id)
        assertEquals(listOf(1_000L, 2_000L, 3_000L), loaded.map { it.point.recordedAtEpochMillis })
    }

    @Test
    fun sparklineDownsamplesAndKeepsEnds() = runTest {
        val id = repository.insertActivity(activity())
        val points = (0 until 200).map { i -> trackPoint(id, i * 1_000L, 40.0 + i * 0.0001) }
        repository.appendTrackPoints(points)
        val sparkline = repository.getSparklinePoints(id, maxPoints = 60)
        // Stride sampling: about maxPoints points, far fewer than the full 200.
        assertTrue(sparkline.size in 60..70, "sparkline size was ${sparkline.size}")
        // Stride sampling starts at the first multiple of the stride, so the
        // first kept point is within the first few original points.
        assertTrue(sparkline.first().latitude < 40.001, "first latitude was ${sparkline.first().latitude}")
        val latitudes = sparkline.map { it.latitude }
        assertEquals(latitudes.sorted(), latitudes)
    }

    @Test
    fun sparklineReturnsAllPointsWhenBelowCap() = runTest {
        val id = repository.insertActivity(activity())
        repository.appendTrackPoints(listOf(trackPoint(id, 0), trackPoint(id, 1_000)))
        assertEquals(2, repository.getSparklinePoints(id).size)
    }

    @Test
    fun deleteActivityRemovesPointsToo() = runTest {
        val id = repository.insertActivityWithPoints(
            activity(),
            listOf(trackPoint(0, 0), trackPoint(0, 1_000))
        )
        repository.deleteActivity(id)
        assertNull(repository.getActivity(id))
        assertTrue(repository.getTrackPoints(id).isEmpty())
        assertEquals(0, repository.countActivities())
    }

    @Test
    fun updateTitlePersists() = runTest {
        val id = repository.insertActivity(activity(title = "Ride Dec 12, 19:03"))
        val stored = repository.getActivity(id)!!
        repository.updateActivity(stored.copy(title = "Evening Loop"))
        assertEquals("Evening Loop", repository.getActivity(id)?.title)
    }

    @Test
    fun observeActivitiesEmitsCurrentList() = runTest {
        assertEquals(0, repository.observeActivities().first().size)
        val id = repository.insertActivity(activity())
        val emitted = repository.observeActivities().first()
        assertEquals(listOf(id), emitted.map { it.id })
    }
}
