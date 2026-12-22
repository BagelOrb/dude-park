package com.bagelorb.dudepark.core.labels

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.data.RoomParkingMarkRepository
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import java.time.Clock
import java.time.Duration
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
class LabelActionsTest {
    private lateinit var database: DudeParkDatabase
    private lateinit var actions: StoredLabelActions
    private var readOnly = false
    private var edits = 0
    private val pins = FakeParkPinRepository()
    private val clock = Clock.fixed(Instant.parse("2026-01-01T12:00:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), DudeParkDatabase::class.java).allowMainThreadQueries().build()
        val editor = LabelEditor(database, clock, readOnly = { readOnly }) { Duration.ofMinutes(5) }
        actions = StoredLabelActions(editor, RoomParkingMarkRepository(database.parkingMarkDao(), clock), pins) { edits++ }
    }

    @After
    fun tearDown() = database.close()

    private suspend fun labels() = database.labelDao().getAll()

    private suspend fun marks() = database.parkingMarkDao().getAll()

    @Test
    fun assigningReportsWhatWasLabelledAndUndoTakesItBack() = runTest {
        val outcome = actions.assign(0, 60_000, LabelClass.VEHICLE, "bus")

        assertEquals(EditOutcome.Edited(EditKind.ASSIGNED, 0, 60_000, LabelClass.VEHICLE, Undo.Labels), outcome)
        assertEquals("bus", labels().single().note)

        actions.undo(Undo.Labels)

        assertEquals(emptyList<Any>(), labels())
        assertEquals(2, edits)
    }

    @Test
    fun aDeletedParkPinComesBackWithUndoAndBothAreBackedUp() = runTest {
        pins.addPin(ParkPin(7, 1000, 52.0, 4.0, Transport.VEHICLE, 0))

        val outcome = actions.deleteParkPin(7, 1000)

        assertEquals(EditOutcome.Edited(EditKind.PIN_DELETED, 1000, 1000, null, Undo.ParkPin(7)), outcome)
        assertEquals(emptyList<ParkPin>(), pins.parked)
        assertEquals(EditOutcome.Refused, actions.deleteParkPin(7, 1000))
        assertEquals(1, edits)

        actions.undo(Undo.ParkPin(7))

        assertEquals(listOf(7L), pins.parked.map { it.id })
        assertEquals(2, edits)
    }

    @Test
    fun clearSplitAndMergeGoThroughTheEditor() = runTest {
        actions.assign(0, 100_000, LabelClass.VEHICLE, null)

        assertEquals(EditOutcome.Unchanged, actions.clear(200_000, 300_000))
        val id = labels().single().id
        assertEquals(EditKind.SPLIT, (actions.split(id, 50_000) as EditOutcome.Edited).kind)
        assertEquals(2, labels().size)
        assertEquals(EditKind.MERGED, (actions.merge(id, com.bagelorb.dudepark.domain.labels.MergeDirection.NEXT) as EditOutcome.Edited).kind)
        assertEquals(1, labels().size)
        assertEquals(EditKind.CLEARED, (actions.clear(0, 100_000) as EditOutcome.Edited).kind)
        assertEquals(0, labels().size)
    }

    @Test
    fun aParkingMarkIsAddedAndUndoDeletesIt() = runTest {
        val outcome = actions.addParkingMark(5_000, 52.0, 5.0) as EditOutcome.Edited

        assertEquals(EditKind.PARKING_ADDED, outcome.kind)
        val mark = marks().single()
        assertEquals(Triple(5_000L, 52.0, 5.0), Triple(mark.timeMillis, mark.lat, mark.lon))

        actions.undo(outcome.undo)

        assertEquals(0, marks().size)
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
        readOnly = true

        assertEquals(EditOutcome.Refused, actions.assign(0, 60_000, LabelClass.STILL, null))
        assertEquals(EditOutcome.Refused, actions.clear(0, 60_000))
        assertEquals(0, edits)
    }

    @Test
    fun resizingReportsTheNewSpanAndUndoTakesItBack() = runTest {
        actions.assign(0, 60_000, LabelClass.VEHICLE, null)
        val id = labels().single().id

        val outcome = actions.resize(id, 0, 120_000)

        assertEquals(EditOutcome.Edited(EditKind.RESIZED, 0, 120_000, LabelClass.VEHICLE, Undo.Labels), outcome)
        actions.undo(Undo.Labels)
        assertEquals(60_000, labels().single().endMillis)
    }

    @Test
    fun movingABoundaryKeepsBothLabelsAndUndoTakesItBack() = runTest {
        actions.assign(0, 120_000, LabelClass.VEHICLE, null)
        actions.split(labels().single().id, 60_000)
        val (first, second) = labels().sortedBy { it.startMillis }

        val outcome = actions.moveBoundary(first.id, second.id, 90_000)

        assertEquals(EditOutcome.Edited(EditKind.MOVED, 90_000, 90_000, null, Undo.Labels), outcome)
        assertEquals(listOf(0L to 90_000L, 90_000L to 120_000L), labels().sortedBy { it.startMillis }.map { it.startMillis to it.endMillis })
        actions.undo(Undo.Labels)
        assertEquals(listOf(60_000L, 120_000L), labels().map { it.endMillis }.sorted())
    }

    @Test
    fun aResizeOrBoundaryMoveIsRefusedWhileReadOnly() = runTest {
        actions.assign(0, 120_000, LabelClass.VEHICLE, null)
        val id = labels().single().id
        readOnly = true

        assertEquals(EditOutcome.Refused, actions.resize(id, 0, 60_000))
        assertEquals(EditOutcome.Refused, actions.moveBoundary(id, id + 1, 60_000))
    }
}
