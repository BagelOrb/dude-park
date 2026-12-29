package com.bagelorb.dudepark.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testDetection
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The real repository on a real in-memory Room database. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Database::class)
class ActivityEstimateRepositoryTest {
    private lateinit var database: DudeParkDatabase
    private lateinit var repository: ActivityEstimateRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, DudeParkDatabase::class.java).allowMainThreadQueries().build()
        repository = RoomActivityEstimateRepository(database.activityEstimateDao())
    }

    @After
    fun tearDown() = database.close()

    private fun estimateAt(time: String, vararg confidences: Pair<ActivityType, Int>) =
        ActivityEstimate(Instant.parse(time), mapOf(*confidences))

    @Test
    fun savedEstimateIsReturnedWithEveryTypeIntact() = runTest {
        val estimate = estimateAt(
            "2026-03-04T05:06:07.089Z",
            ActivityType.IN_VEHICLE to 1, ActivityType.ON_BICYCLE to 2, ActivityType.ON_FOOT to 3, ActivityType.WALKING to 4,
            ActivityType.RUNNING to 5, ActivityType.STILL to 6, ActivityType.TILTING to 7, ActivityType.UNKNOWN to 8,
        )
        repository.save(estimate)

        assertEquals(listOf(estimate), repository.observeAll().first())
    }

    @Test
    fun typesThatWereNotReportedStayMissing() = runTest {
        val estimate = estimateAt("2026-03-04T05:06:07Z", ActivityType.STILL to 0, ActivityType.WALKING to 100)
        repository.save(estimate)

        assertEquals(mapOf(ActivityType.STILL to 0, ActivityType.WALKING to 100), repository.observeAll().first().single().confidences)
    }

    @Test
    fun observeAllIsOldestFirstWhateverTheSaveOrder() = runTest {
        val early = estimateAt("2026-01-01T10:00:00Z", ActivityType.STILL to 90)
        val late = estimateAt("2026-01-01T10:01:00Z", ActivityType.WALKING to 80)
        repository.save(late)
        repository.save(early)

        assertEquals(listOf(early, late), repository.observeAll().first())
    }

    @Test
    fun latestIsNullWhenEmpty() = runTest {
        assertNull(repository.observeLatest().first())
    }

    @Test
    fun latestIsTheNewestByTimeNotTheLastSaved() = runTest {
        val newest = estimateAt("2026-01-01T10:05:00Z", ActivityType.IN_VEHICLE to 70)
        repository.save(newest)
        repository.save(estimateAt("2026-01-01T10:00:00Z", ActivityType.STILL to 90))

        assertEquals(newest, repository.observeLatest().first())
    }

    @Test
    fun observeAllEmitsAgainWhenAnEstimateIsSaved() = runTest {
        repository.observeAll().test {
            assertEquals(emptyList<ActivityEstimate>(), awaitItem())
            val estimate = estimateAt("2026-01-01T10:00:00Z", ActivityType.STILL to 90)
            repository.save(estimate)
            assertEquals(listOf(estimate), awaitItem())
        }
    }

    @Test
    fun countFollowsTheStoredEstimates() = runTest {
        repository.observeCount().test {
            assertEquals(0, awaitItem())
            repository.save(estimateAt("2026-01-01T10:00:00Z", ActivityType.STILL to 90))
            assertEquals(1, awaitItem())
        }
    }

    private fun estimateAtMinute(minute: Long) = estimateAt(Instant.parse("2026-01-01T10:00:00Z").plusSeconds(60 * minute).toString(), ActivityType.STILL to 90)

    private val maxAge = testDetection.estimateMaxAge

    private fun minuteMillis(minute: Long) = estimateAtMinute(minute).time.toEpochMilli()

    @Test
    fun observeBetweenReturnsAnEstimateOneMinuteBeforeFromBecauseTheFirstLocStillNeedsIt() = runTest {
        repository.save(estimateAtMinute(9))

        assertEquals(listOf(estimateAtMinute(9)), repository.observeBetween(TimeWindow(minuteMillis(10), null), maxAge).first())
    }

    @Test
    fun observeBetweenDoesNotReturnAnEstimateThreeMinutesBeforeFrom() = runTest {
        repository.save(estimateAtMinute(7))

        assertEquals(emptyList<ActivityEstimate>(), repository.observeBetween(TimeWindow(minuteMillis(10), null), maxAge).first())
    }

    @Test
    fun observeBetweenExcludesTheToBound() = runTest {
        repository.save(estimateAtMinute(10))
        repository.save(estimateAtMinute(11))

        assertEquals(listOf(estimateAtMinute(10)), repository.observeBetween(TimeWindow(minuteMillis(5), minuteMillis(11)), maxAge).first())
    }

    @Test
    fun observeBetweenWithNoBoundsReturnsEverythingOldestFirst() = runTest {
        repository.save(estimateAtMinute(2))
        repository.save(estimateAtMinute(1))

        assertEquals(listOf(estimateAtMinute(1), estimateAtMinute(2)), repository.observeBetween(TimeWindow(null, null), maxAge).first())
    }

    @Test
    fun aLongerMaxAgeReachesFurtherBackBeforeFrom() = runTest {
        repository.save(estimateAtMinute(7))

        assertEquals(listOf(estimateAtMinute(7)), repository.observeBetween(TimeWindow(minuteMillis(10), null), Duration.ofMinutes(3)).first())
    }
}
