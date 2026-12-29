package com.bagelorb.dudepark.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The parking mark repository on a real in-memory Room database. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Database::class)
class ParkingMarkRepositoryTest {
    private val minute = 60_000L
    private lateinit var database: DudeParkDatabase
    private lateinit var marks: RoomParkingMarkRepository
    private val clock = TestClock()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, DudeParkDatabase::class.java).allowMainThreadQueries().build()
        marks = RoomParkingMarkRepository(database.parkingMarkDao(), clock)
    }

    @After
    fun tearDown() = database.close()

    private fun window(from: Long, to: Long) = TimeWindow(from * minute, to * minute)

    @Test
    fun aParkingMarkIsAddedMovedAnnotatedAndDeleted() = runBlocking {
        val mark = checkNotNull(marks.add(5 * minute, LatLon(52.0, 4.0, 12f), " "))
        assertEquals(12f, mark.accuracyMeters)
        assertNull(mark.note) // blank is none
        assertEquals(clock.millis(), mark.createdMillis)

        marks.move(mark.id, 6 * minute, LatLon(53.0, 5.0, 6f))
        marks.setNote(mark.id, "garage")
        val stored = marks.observeBetween(TimeWindow(null, null)).first().single()
        assertEquals(listOf(6 * minute, 53.0, 5.0, 6f, "garage"), listOf(stored.timeMillis, stored.latitude, stored.longitude, stored.accuracyMeters, stored.note))

        marks.delete(mark.id)
        assertEquals(0, marks.observeCount().first())
    }

    @Test
    fun marksAreReadByTimeWindowWithTheEndExcluded() = runBlocking {
        marks.add(10 * minute, LatLon(1.0, 1.0), null)
        marks.add(20 * minute, LatLon(2.0, 2.0), null)

        assertEquals(listOf(10 * minute), marks.observeBetween(window(0, 20)).first().map { it.timeMillis })
        assertEquals(1, marks.count(window(0, 20)))
    }

    @Test
    fun movingOrAnnotatingAMissingMarkReturnsFalse() = runBlocking {
        assertEquals(false, marks.move(9, 0, LatLon(0.0, 0.0)))
        assertEquals(false, marks.setNote(9, "x"))
    }

    @Test
    fun aDeletedMarkIsPutBackExactlyAsItWasAndOnlyOnce() = runBlocking {
        val mark = checkNotNull(marks.add(5 * minute, LatLon(52.0, 4.0), "garage"))
        marks.delete(mark.id)
        clock.advance(java.time.Duration.ofMinutes(1))

        assertEquals(true, marks.restore(mark))
        assertEquals(false, marks.restore(mark))
        assertEquals(listOf(mark), marks.observeBetween(TimeWindow(null, null)).first())
    }
}
