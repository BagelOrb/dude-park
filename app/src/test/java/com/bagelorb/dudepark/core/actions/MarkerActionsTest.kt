package com.bagelorb.dudepark.core.actions

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.data.RoomParkingMarkRepository
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.NoParkingMarks
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MarkerActionsTest {
    private lateinit var database: DudeParkDatabase
    private lateinit var actions: StoredMarkerActions
    private var edits = 0
    private val pins = FakeParkPinRepository()
    private val clock = Clock.fixed(Instant.parse("2026-01-01T12:00:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), DudeParkDatabase::class.java)
            .allowMainThreadQueries().build()
        actions = actionsOn(RoomParkingMarkRepository(database.parkingMarkDao(), clock))
    }

    private fun actionsOn(parkingMarks: ParkingMarkRepository) = StoredMarkerActions(parkingMarks, pins) { edits++ }

    @After
    fun tearDown() = database.close()

    private suspend fun marks() = database.parkingMarkDao().getAll()

    @Test
    fun aDeletedParkPinComesBackWithUndoAndBothAreBackedUp() = runTest {
        pins.addPin(ParkPin(7, 1000, 52.0, 4.0, Transport.VEHICLE, 0))

        val outcome = actions.deleteParkPin(7, 1000)

        assertEquals(EditOutcome.Edited(EditKind.PIN_DELETED, 1000, Undo.ParkPin(7)), outcome)
        assertEquals(emptyList<ParkPin>(), pins.parked)
        assertEquals(EditOutcome.Refused, actions.deleteParkPin(7, 1000))
        assertEquals(1, edits)

        actions.undo(Undo.ParkPin(7))

        assertEquals(listOf(7L), pins.parked.map { it.id })
        assertEquals(2, edits)
    }

    @Test
    fun aParkingMarkIsAddedAndUndoDeletesIt() = runTest {
        val outcome = actions.addParkingMark(5_000, 52.0, 5.0) as EditOutcome.Edited

        assertEquals(EditKind.PARKING_ADDED, outcome.kind)
        val mark = marks().single()
        assertEquals(Triple(5_000L, 52.0, 5.0), Triple(mark.timeMillis, mark.lat, mark.lon))

        actions.undo(outcome.undo)

        assertEquals(0, marks().size)
        assertEquals(2, edits)
    }

    @Test
    fun aParkingMarkCanBeDeleted() = runTest {
        actions.addParkingMark(5_000, 52.0, 5.0)

        val outcome = actions.deleteParkingMark(marks().single().id, 5_000) as EditOutcome.Edited

        assertEquals(EditKind.PARKING_DELETED, outcome.kind)
        assertEquals(0, marks().size)
    }

    @Test
    fun aRefusedEditReportsItAndTriggersNothing() = runTest {
        val refusing = actionsOn(NoParkingMarks) // as while an export is open

        assertEquals(EditOutcome.Refused, refusing.addParkingMark(5_000, 52.0, 5.0))
        assertEquals(EditOutcome.Refused, refusing.deleteParkingMark(1, 5_000))
        assertEquals(0, edits)
    }
}
