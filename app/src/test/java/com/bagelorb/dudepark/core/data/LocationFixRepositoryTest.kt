package com.bagelorb.dudepark.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.testing.aFix
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The real repository on a real in-memory Room database. */
@RunWith(RobolectricTestRunner::class)
class LocationFixRepositoryTest {
    private lateinit var database: DudeParkDatabase
    private lateinit var repository: LocationFixRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, DudeParkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = RoomLocationFixRepository(database.locationFixDao())
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun savedFixIsReturnedWithAllFieldsIntact() = runTest {
        val fix = LocationFix(
            latitude = 52.370216,
            longitude = 4.895168,
            accuracyMeters = 3.5f,
            altitudeMeters = -1.5,
            speedMetersPerSecond = 1.25f,
            bearingDegrees = 90f,
            time = Instant.parse("2026-03-04T05:06:07.089Z"),
            provider = "fused",
        )
        repository.save(fix)

        assertEquals(listOf(fix), repository.observeAll().first())
    }

    @Test
    fun missingOptionalValuesStayNull() = runTest {
        val fix = aFix(accuracyMeters = null)
        repository.save(fix)

        val stored = repository.observeAll().first().single()
        assertNull(stored.accuracyMeters)
        assertNull(stored.altitudeMeters)
        assertNull(stored.speedMetersPerSecond)
        assertNull(stored.bearingDegrees)
    }

    @Test
    fun observeAllIsOldestFirstWhateverTheSaveOrder() = runTest {
        val early = aFix(latitude = 1.0, time = Instant.parse("2026-01-01T10:00:00Z"))
        val middle = aFix(latitude = 2.0, time = Instant.parse("2026-01-01T10:01:00Z"))
        val late = aFix(latitude = 3.0, time = Instant.parse("2026-01-01T10:02:00Z"))
        repository.save(late)
        repository.save(early)
        repository.save(middle)

        assertEquals(listOf(early, middle, late), repository.observeAll().first())
    }

    @Test
    fun countIsZeroWhenEmptyAndGrowsWithEverySave() = runTest {
        repository.observeCount().test {
            assertEquals(0, awaitItem())
            repository.save(aFix(time = Instant.parse("2026-01-01T10:00:00Z")))
            assertEquals(1, awaitItem())
            repository.save(aFix(time = Instant.parse("2026-01-01T10:01:00Z")))
            assertEquals(2, awaitItem())
        }
    }

    @Test
    fun latestIsNullWhenEmpty() = runTest {
        assertNull(repository.observeLatest().first())
    }

    @Test
    fun latestIsTheNewestByTimeNotTheLastSaved() = runTest {
        val newest = aFix(latitude = 9.0, time = Instant.parse("2026-01-01T10:05:00Z"))
        repository.save(newest)
        repository.save(aFix(latitude = 1.0, time = Instant.parse("2026-01-01T10:00:00Z")))

        assertEquals(newest, repository.observeLatest().first())
    }

    @Test
    fun oldestIsNullWhenEmpty() = runTest {
        assertNull(repository.observeOldest().first())
    }

    @Test
    fun oldestIsTheEarliestByTimeNotTheFirstSaved() = runTest {
        val oldest = aFix(latitude = 1.0, time = Instant.parse("2026-01-01T10:00:00Z"))
        repository.save(aFix(latitude = 9.0, time = Instant.parse("2026-01-01T10:05:00Z")))
        repository.save(oldest)

        assertEquals(oldest, repository.observeOldest().first())
    }

    @Test
    fun observeAllEmitsAgainWhenAFixIsSaved() = runTest {
        repository.observeAll().test {
            assertEquals(emptyList<LocationFix>(), awaitItem())
            val fix = aFix()
            repository.save(fix)
            assertEquals(listOf(fix), awaitItem())
        }
    }

    private fun fixAtMinute(minute: Long) = aFix(time = Instant.parse("2026-01-01T10:00:00Z").plusSeconds(60 * minute))

    private fun minuteMillis(minute: Long) = fixAtMinute(minute).time.toEpochMilli()

    @Test
    fun observeBetweenIncludesTheFromBoundAndExcludesTheToBound() = runTest {
        (0L..5L).forEach { repository.save(fixAtMinute(it)) }

        val times = repository.observeBetween(TimeWindow(minuteMillis(1), minuteMillis(4))).first().map { it.time }

        assertEquals(listOf(fixAtMinute(1).time, fixAtMinute(2).time, fixAtMinute(3).time), times)
    }

    @Test
    fun observeBetweenWithNoBoundsReturnsEverything() = runTest {
        (0L..2L).forEach { repository.save(fixAtMinute(it)) }

        assertEquals(3, repository.observeBetween(TimeWindow(null, null)).first().size)
    }

    @Test
    fun observeBetweenWithOnlyAFromBoundHasAnOpenEnd() = runTest {
        (0L..3L).forEach { repository.save(fixAtMinute(it)) }

        assertEquals(2, repository.observeBetween(TimeWindow(minuteMillis(2), null)).first().size)
    }

    @Test
    fun observeBetweenIsOldestFirstWhateverTheSaveOrder() = runTest {
        listOf(3L, 1L, 2L).forEach { repository.save(fixAtMinute(it)) }

        val times = repository.observeBetween(TimeWindow(null, null)).first().map { it.time }

        assertEquals(listOf(fixAtMinute(1).time, fixAtMinute(2).time, fixAtMinute(3).time), times)
    }

    @Test
    fun observeBetweenEmitsAgainWhenAFixInTheWindowIsSaved() = runTest {
        repository.observeBetween(TimeWindow(minuteMillis(0), null)).test {
            assertEquals(0, awaitItem().size)
            repository.save(fixAtMinute(1))
            assertEquals(1, awaitItem().size)
        }
    }
}
