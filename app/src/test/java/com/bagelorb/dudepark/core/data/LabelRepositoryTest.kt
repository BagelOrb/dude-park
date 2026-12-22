package com.bagelorb.dudepark.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.labels.LabelEditor
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.testLabelEditor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The label and parking mark repositories on a real in-memory Room database. */
@RunWith(RobolectricTestRunner::class)
class LabelRepositoryTest {
    private val minute = 60_000L
    private lateinit var database: DudeParkDatabase
    private lateinit var labels: RoomLabelRepository
    private lateinit var marks: RoomParkingMarkRepository
    private lateinit var editor: LabelEditor
    private val clock = TestClock()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, DudeParkDatabase::class.java).allowMainThreadQueries().build()
        labels = RoomLabelRepository(database.labelDao())
        marks = RoomParkingMarkRepository(database.parkingMarkDao(), clock)
        editor = testLabelEditor(database, clock)
    }

    @After
    fun tearDown() = database.close()

    private fun window(from: Long, to: Long) = TimeWindow(from * minute, to * minute)

    @Test
    fun observeBetweenReturnsTheLabelsOverlappingTheWindowUnclipped() = runBlocking {
        editor.assign(0, 10 * minute, LabelClass.STILL) // ends exactly at the window start: not overlapping
        editor.assign(20 * minute, 40 * minute, LabelClass.VEHICLE) // straddles the start
        editor.assign(60 * minute, 70 * minute, LabelClass.ON_FOOT) // starts exactly at the window end: not overlapping
        editor.assign(50 * minute, 55 * minute, LabelClass.BICYCLE)

        val inWindow = labels.observeBetween(window(10, 60)).first()

        assertEquals(listOf(LabelClass.VEHICLE, LabelClass.BICYCLE), inWindow.map { it.labelClass })
        assertEquals(20 * minute, inWindow.first().startMillis)
    }

    @Test
    fun countAndLabelledTimeCoverAllLabels() = runBlocking {
        editor.assign(0, 10 * minute, LabelClass.STILL)
        editor.assign(20 * minute, 50 * minute, LabelClass.VEHICLE)

        assertEquals(2, labels.observeCount().first())
        assertEquals(40 * minute, labels.observeLabelledMillis().first())
        assertEquals(1, labels.count(window(15, 25)))
    }

    @Test
    fun labelledTimeIsZeroWithNoLabels() = runBlocking {
        assertEquals(0L, labels.observeLabelledMillis().first())
    }

    @Test
    fun labelsAreReadInChunks() = runBlocking {
        repeat(5) { editor.assign(it * 20 * minute, (it * 20 + 10) * minute, LabelClass.STILL) }
        val sizes = mutableListOf<Int>()

        labels.readInChunks(TimeWindow(null, null), 2) { sizes += it.size }

        assertEquals(listOf(2, 2, 1), sizes)
    }

    @Test
    fun aParkingMarkIsAddedMovedAnnotatedAndDeleted() = runBlocking {
        val mark = checkNotNull(marks.add(5 * minute, 52.0, 4.0, " "))
        assertNull(mark.note) // blank is none
        assertEquals(clock.millis(), mark.createdMillis)

        marks.move(mark.id, 6 * minute, 53.0, 5.0)
        marks.setNote(mark.id, "garage")
        val stored = marks.observeBetween(TimeWindow(null, null)).first().single()
        assertEquals(listOf(6 * minute, 53.0, 5.0, "garage"), listOf(stored.timeMillis, stored.latitude, stored.longitude, stored.note))

        marks.delete(mark.id)
        assertEquals(0, marks.observeCount().first())
    }

    @Test
    fun marksAreReadByTimeWindowWithTheEndExcluded() = runBlocking {
        marks.add(10 * minute, 1.0, 1.0, null)
        marks.add(20 * minute, 2.0, 2.0, null)

        assertEquals(listOf(10 * minute), marks.observeBetween(window(0, 20)).first().map { it.timeMillis })
        assertEquals(1, marks.count(window(0, 20)))
    }

    @Test
    fun movingOrAnnotatingAMissingMarkReturnsFalse() = runBlocking {
        assertEquals(false, marks.move(9, 0, 0.0, 0.0))
        assertEquals(false, marks.setNote(9, "x"))
    }
}
