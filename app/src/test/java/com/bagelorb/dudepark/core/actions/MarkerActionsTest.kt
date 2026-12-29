package com.bagelorb.dudepark.core.actions

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.data.RoomClassCorrectionRepository
import com.bagelorb.dudepark.core.data.RoomParkingMarkRepository
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.NoParkingMarks
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Database::class)
class MarkerActionsTest {
    private lateinit var database: DudeParkDatabase
    private lateinit var actions: StoredMarkerActions
    private var edits = 0
    private val classChanges = mutableListOf<Long>()
    private val ride = ActivityPeriod(1000, 2000, ActivityClass.BICYCLE)
    private val pins = FakeParkPinRepository()
    private val clock = Clock.fixed(Instant.parse("2026-01-01T12:00:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), DudeParkDatabase::class.java)
            .allowMainThreadQueries().build()
        actions = actionsOn(RoomParkingMarkRepository(database.parkingMarkDao(), clock))
    }

    private fun actionsOn(parkingMarks: ParkingMarkRepository) = StoredMarkerActions(
        parkingMarks, pins, RoomClassCorrectionRepository(database.classCorrectionDao(), clock), onClassesChanged = { classChanges += it },
    ) { edits++ }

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
        val outcome = actions.addParkingMark(5_000, LatLon(52.0, 5.0)) as EditOutcome.Edited

        assertEquals(EditKind.PARKING_ADDED, outcome.kind)
        val mark = marks().single()
        assertEquals(Triple(5_000L, 52.0, 5.0), Triple(mark.timeMillis, mark.lat, mark.lon))

        actions.undo(outcome.undo)

        assertEquals(0, marks().size)
        assertEquals(2, edits)
    }

    @Test
    fun aParkingMarkCanBeDeleted() = runTest {
        actions.addParkingMark(5_000, LatLon(52.0, 5.0))

        val outcome = actions.deleteParkingMark(marks().single().id, 5_000) as EditOutcome.Edited

        assertEquals(EditKind.PARKING_DELETED, outcome.kind)
        assertEquals(0, marks().size)
    }

    @Test
    fun aRefusedEditReportsItAndTriggersNothing() = runTest {
        val refusing = actionsOn(NoParkingMarks) // as while an export is open

        assertEquals(EditOutcome.Refused, refusing.addParkingMark(5_000, LatLon(52.0, 5.0)))
        assertEquals(EditOutcome.Refused, refusing.deleteParkingMark(1, 5_000))
        assertEquals(0, edits)
    }
    private suspend fun corrections() = database.classCorrectionDao().getAll().map { Triple(it.startMillis, it.endMillis, it.activityClass) }

    @Test
    fun aMergeIsStoredAsACorrectionAndUndoTakesItBack() = runTest {
        val outcome = actions.mergePeriod(ride, ActivityClass.VEHICLE) as EditOutcome.Edited

        assertEquals(EditKind.PERIOD_MERGED, outcome.kind)
        assertEquals(listOf(Triple(1000L, 2000L, "VEHICLE")), corrections())
        assertEquals(1 to listOf(1000L), edits to classChanges)

        actions.undo(outcome.undo)

        assertEquals(emptyList<Any>(), corrections())
        assertEquals(2 to listOf(1000L, 1000L), edits to classChanges)
    }

    @Test
    fun theMergesInAPeriodCanBeUndoneLaterAndOthersStay() = runTest {
        actions.mergePeriod(ride, ActivityClass.VEHICLE)
        actions.mergePeriod(ActivityPeriod(5000, 6000, ActivityClass.STILL), ActivityClass.ON_FOOT)
        val drive = ActivityPeriod(500, 5000, ActivityClass.VEHICLE)

        val outcome = actions.undoMerges(drive)

        assertEquals(EditOutcome.Edited(EditKind.MERGES_UNDONE, 500, Undo.None), outcome)
        assertEquals(listOf(Triple(5000L, 6000L, "ON_FOOT")), corrections())
        assertEquals(EditOutcome.Refused, actions.undoMerges(drive))
        assertEquals(3 to listOf(1000L, 5000L, 500L), edits to classChanges)
    }
}
