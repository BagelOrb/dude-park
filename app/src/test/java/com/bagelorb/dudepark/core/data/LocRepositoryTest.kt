package com.bagelorb.dudepark.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.LocExtra
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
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
class LocRepositoryTest {
    private lateinit var database: DudeParkDatabase
    private lateinit var repository: LocRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, DudeParkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = RoomLocRepository(database.locDao())
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun savedLocIsReturnedWithAllFieldsIntact() = runTest {
        val loc = Loc(
            latitude = 52.370216,
            longitude = 4.895168,
            accuracyMeters = 3.5f,
            altitudeMeters = -1.5,
            speedMetersPerSecond = 1.25f,
            bearingDegrees = 90f,
            time = Instant.parse("2026-03-04T05:06:07.089Z"),
            provider = "fused",
            extra = LocExtra(0.4f),
        )
        repository.save(loc)

        assertEquals(listOf(loc), repository.observeAll().first())
    }

    @Test
    fun missingOptionalValuesStayNull() = runTest {
        val loc = aLoc(accuracyMeters = null)
        repository.save(loc)

        val stored = repository.observeAll().first().single()
        assertNull(stored.accuracyMeters)
        assertNull(stored.altitudeMeters)
        assertNull(stored.speedMetersPerSecond)
        assertNull(stored.bearingDegrees)
        assertNull(stored.extra)
    }

    @Test
    fun observeAllIsOldestFirstWhateverTheSaveOrder() = runTest {
        val early = aLoc(latitude = 1.0, time = Instant.parse("2026-01-01T10:00:00Z"))
        val middle = aLoc(latitude = 2.0, time = Instant.parse("2026-01-01T10:01:00Z"))
        val late = aLoc(latitude = 3.0, time = Instant.parse("2026-01-01T10:02:00Z"))
        repository.save(late)
        repository.save(early)
        repository.save(middle)

        assertEquals(listOf(early, middle, late), repository.observeAll().first())
    }

    @Test
    fun countIsZeroWhenEmptyAndGrowsWithEverySave() = runTest {
        repository.observeCount().test {
            assertEquals(0, awaitItem())
            repository.save(aLoc(time = Instant.parse("2026-01-01T10:00:00Z")))
            assertEquals(1, awaitItem())
            repository.save(aLoc(time = Instant.parse("2026-01-01T10:01:00Z")))
            assertEquals(2, awaitItem())
        }
    }

    @Test
    fun latestIsNullWhenEmpty() = runTest {
        assertNull(repository.observeLatest().first())
    }

    @Test
    fun latestIsTheNewestByTimeNotTheLastSaved() = runTest {
        val newest = aLoc(latitude = 9.0, time = Instant.parse("2026-01-01T10:05:00Z"))
        repository.save(newest)
        repository.save(aLoc(latitude = 1.0, time = Instant.parse("2026-01-01T10:00:00Z")))

        assertEquals(newest, repository.observeLatest().first())
    }

    @Test
    fun oldestIsNullWhenEmpty() = runTest {
        assertNull(repository.observeOldest().first())
    }

    @Test
    fun oldestIsTheEarliestByTimeNotTheFirstSaved() = runTest {
        val oldest = aLoc(latitude = 1.0, time = Instant.parse("2026-01-01T10:00:00Z"))
        repository.save(aLoc(latitude = 9.0, time = Instant.parse("2026-01-01T10:05:00Z")))
        repository.save(oldest)

        assertEquals(oldest, repository.observeOldest().first())
    }

    @Test
    fun observeAllEmitsAgainWhenALocIsSaved() = runTest {
        repository.observeAll().test {
            assertEquals(emptyList<Loc>(), awaitItem())
            val loc = aLoc()
            repository.save(loc)
            assertEquals(listOf(loc), awaitItem())
        }
    }

    private fun locAtMinute(minute: Long) = aLoc(time = Instant.parse("2026-01-01T10:00:00Z").plusSeconds(60 * minute))

    private fun minuteMillis(minute: Long) = locAtMinute(minute).time.toEpochMilli()

    @Test
    fun observeBetweenIncludesTheFromBoundAndExcludesTheToBound() = runTest {
        (0L..5L).forEach { repository.save(locAtMinute(it)) }

        val times = repository.observeBetween(TimeWindow(minuteMillis(1), minuteMillis(4))).first().map { it.time }

        assertEquals(listOf(locAtMinute(1).time, locAtMinute(2).time, locAtMinute(3).time), times)
    }

    @Test
    fun observeBetweenWithNoBoundsReturnsEverything() = runTest {
        (0L..2L).forEach { repository.save(locAtMinute(it)) }

        assertEquals(3, repository.observeBetween(TimeWindow(null, null)).first().size)
    }

    @Test
    fun observeBetweenWithOnlyAFromBoundHasAnOpenEnd() = runTest {
        (0L..3L).forEach { repository.save(locAtMinute(it)) }

        assertEquals(2, repository.observeBetween(TimeWindow(minuteMillis(2), null)).first().size)
    }

    @Test
    fun observeBetweenIsOldestFirstWhateverTheSaveOrder() = runTest {
        listOf(3L, 1L, 2L).forEach { repository.save(locAtMinute(it)) }

        val times = repository.observeBetween(TimeWindow(null, null)).first().map { it.time }

        assertEquals(listOf(locAtMinute(1).time, locAtMinute(2).time, locAtMinute(3).time), times)
    }

    @Test
    fun observeBetweenEmitsAgainWhenALocInTheWindowIsSaved() = runTest {
        repository.observeBetween(TimeWindow(minuteMillis(0), null)).test {
            assertEquals(0, awaitItem().size)
            repository.save(locAtMinute(1))
            assertEquals(1, awaitItem().size)
        }
    }
}
