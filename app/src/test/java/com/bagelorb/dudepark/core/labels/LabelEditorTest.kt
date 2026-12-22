package com.bagelorb.dudepark.core.labels

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.data.RoomLabelRepository
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.testLabelEditor
import com.bagelorb.dudepark.domain.labels.MergeDirection
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The real editor on a real in-memory Room database. */
@RunWith(RobolectricTestRunner::class)
class LabelEditorTest {
    private val minute = 60_000L
    private lateinit var database: DudeParkDatabase
    private lateinit var editor: LabelEditor
    private lateinit var repository: RoomLabelRepository
    private val clock = TestClock()
    private var maxGap = Duration.ofMinutes(5)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, DudeParkDatabase::class.java).allowMainThreadQueries().build()
        editor = testLabelEditor(database, clock, maxGap = { maxGap })
        repository = RoomLabelRepository(database.labelDao())
    }

    @After
    fun tearDown() = database.close()

    private fun labels(): List<Label> = runBlocking { repository.observeBetween(TimeWindow(null, null)).first() }

    private fun List<Label>.shape() = map { Triple(it.startMillis / minute, it.endMillis / minute, it.labelClass) }

    @Test
    fun assignStoresTheLabel() = runBlocking {
        editor.assign(10 * minute, 20 * minute, LabelClass.VEHICLE, "to work")

        val stored = labels().single()
        assertEquals(listOf(Triple(10L, 20L, LabelClass.VEHICLE)), labels().shape())
        assertEquals("to work", stored.note)
        assertEquals(clock.millis(), stored.createdMillis)
    }

    @Test
    fun undoRestoresTheRowsAndTheirIdsAndRedoRepeatsTheEdit() = runBlocking {
        editor.assign(0, 60 * minute, LabelClass.STILL)
        val original = labels()
        editor.assign(20 * minute, 30 * minute, LabelClass.VEHICLE) // splits the still label
        val edited = labels()

        editor.undo()
        assertEquals(original, labels())
        editor.redo()
        assertEquals(edited, labels())
    }

    @Test
    fun undoGoesBackOneEditAtATimeInReverseOrder() = runBlocking {
        editor.assign(0, 10 * minute, LabelClass.STILL)
        editor.assign(20 * minute, 30 * minute, LabelClass.VEHICLE)
        editor.assign(40 * minute, 50 * minute, LabelClass.BICYCLE)

        editor.undo()
        assertEquals(listOf(LabelClass.STILL, LabelClass.VEHICLE), labels().map { it.labelClass })
        editor.undo()
        assertEquals(listOf(LabelClass.STILL), labels().map { it.labelClass })
    }

    @Test
    fun aNewEditAfterAnUndoClearsTheRedoStack() = runBlocking {
        editor.assign(0, 10 * minute, LabelClass.STILL)
        editor.undo()
        editor.assign(20 * minute, 30 * minute, LabelClass.VEHICLE)

        assertNull(editor.redo())
        assertEquals(0, editor.redoDepth)
    }

    @Test
    fun undoAndRedoWithNothingToDoReturnNull() = runBlocking {
        assertNull(editor.undo())
        assertNull(editor.redo())
    }

    @Test
    fun theUndoStackKeepsOnlyTheLast50Edits() = runBlocking {
        repeat(51) { editor.assign(it * 20 * minute, (it * 20 + 10) * minute, LabelClass.VEHICLE) }

        assertEquals(50, editor.undoDepth)
        repeat(50) { editor.undo() }
        assertNull(editor.undo())
        assertEquals(1, labels().size) // the first edit fell off the stack and stays
    }

    @Test
    fun aRefusedOrEmptyEditIsNotOnTheStack() = runBlocking {
        editor.assign(0, 5_000, LabelClass.VEHICLE) // under 10 s: refused
        editor.clear(0, 10 * minute) // nothing to clear

        assertEquals(0, editor.undoDepth)
        assertTrue(labels().isEmpty())
    }

    @Test
    fun clearHistoryEmptiesBothStacks() = runBlocking {
        editor.assign(0, 10 * minute, LabelClass.STILL)
        editor.assign(20 * minute, 30 * minute, LabelClass.STILL)
        editor.undo()

        editor.clearHistory()

        assertEquals(0, editor.undoDepth)
        assertEquals(0, editor.redoDepth)
    }

    @Test
    fun anEditThatFailsHalfWayChangesNothing() = runBlocking {
        editor.assign(0, 60 * minute, LabelClass.STILL)
        val before = labels()
        database.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail BEFORE INSERT ON labels WHEN NEW.note = 'boom' BEGIN SELECT RAISE(ABORT, 'boom'); END",
        )

        val failure = runCatching { editor.assign(20 * minute, 30 * minute, LabelClass.VEHICLE, "boom") } // trims the old row, then inserts

        assertTrue(failure.isFailure)
        assertEquals(before, labels())
        assertEquals(1, editor.undoDepth)
    }

    @Test
    fun anEditAtTheEdgeOfTheVisibleWindowStillSeesItsNeighbourOutsideIt() = runBlocking {
        editor.assign(0, 30 * minute, LabelClass.VEHICLE)
        editor.assign(32 * minute, 40 * minute, LabelClass.STILL) // the neighbour, 2 min later: within maxGap

        editor.merge(editor.labelIdAt(32 * minute), MergeDirection.PREVIOUS)

        assertEquals(listOf(Triple(0L, 40L, LabelClass.VEHICLE)), labels().shape())
    }

    @Test
    fun aNeighbourFurtherAwayThanMaxGapIsNotSeen() = runBlocking {
        editor.assign(0, 30 * minute, LabelClass.VEHICLE)
        editor.assign(40 * minute, 50 * minute, LabelClass.STILL)

        assertNull(editor.merge(editor.labelIdAt(40 * minute), MergeDirection.PREVIOUS))
    }

    @Test
    fun splitSetClassSetNoteResizeAndDeleteWork() = runBlocking {
        editor.assign(0, 60 * minute, LabelClass.STILL)
        val id = labels().single().id

        editor.split(id, 30 * minute)
        assertEquals(listOf(Triple(0L, 30L, LabelClass.STILL), Triple(30L, 60L, LabelClass.STILL)), labels().shape())
        editor.setClass(id, LabelClass.ON_FOOT)
        editor.setNote(id, "park")
        editor.resize(id, 0, 20 * minute)
        assertEquals(listOf(Triple(0L, 20L, LabelClass.ON_FOOT), Triple(30L, 60L, LabelClass.STILL)), labels().shape())
        assertEquals("park", labels().first().note)
        editor.delete(id)
        assertEquals(1, labels().size)
    }

    @Test
    fun anEditOfALabelThatNoLongerExistsIsRefused() = runBlocking {
        assertNull(editor.setClass(99, LabelClass.VEHICLE))
    }

    @Test
    fun undoingAnAssignThatJoinedLabelsRestoresAllOfThem() = runBlocking {
        editor.assign(0, 10 * minute, LabelClass.VEHICLE)
        editor.assign(20 * minute, 30 * minute, LabelClass.VEHICLE)
        val before = labels()

        editor.assign(10 * minute, 20 * minute, LabelClass.VEHICLE)
        assertEquals(1, labels().size)
        editor.undo()

        assertEquals(before, labels())
        assertFalse(before.isEmpty())
    }

    private suspend fun LabelEditor.labelIdAt(millis: Long): Long = labels().first { it.startMillis == millis }.id

    @Test
    fun aGapOfExactlyMaxGapIsStillSeenByTheLoad() = runBlocking {
        editor.assign(0, 30 * minute, LabelClass.VEHICLE)
        editor.assign(35 * minute, 40 * minute, LabelClass.STILL)

        editor.merge(editor.labelIdAt(35 * minute), MergeDirection.PREVIOUS)

        assertEquals(listOf(Triple(0L, 40L, LabelClass.VEHICLE)), labels().shape())
    }

    @Test
    fun whileAnImportIsOpenEveryEditIsRefused() = runBlocking {
        var viewingImport = false
        val guarded = LabelEditor(database, clock, readOnly = { viewingImport }) { maxGap }
        guarded.assign(0, 10 * minute, LabelClass.STILL)
        guarded.assign(20 * minute, 30 * minute, LabelClass.STILL)
        guarded.undo()
        val before = labels()
        val id = before.single().id
        viewingImport = true

        assertNull(guarded.assign(40 * minute, 50 * minute, LabelClass.VEHICLE))
        assertNull(guarded.clear(0, 10 * minute))
        assertNull(guarded.split(id, 5 * minute))
        assertNull(guarded.setClass(id, LabelClass.VEHICLE))
        assertNull(guarded.setNote(id, "x"))
        assertNull(guarded.delete(id))
        assertNull(guarded.resize(id, 0, 5 * minute))
        assertNull(guarded.undo())
        assertNull(guarded.redo())
        assertEquals(before, labels())
    }

    @Test
    fun clearingTheHistoryWaitsForWhatIsChangingTheData() = runBlocking {
        editor.assign(0, 10 * minute, LabelClass.STILL)
        val gate = CompletableDeferred<Unit>()
        val replacing = launch(start = CoroutineStart.UNDISPATCHED) { editor.replaceData { gate.await() } }

        val clearing = launch(start = CoroutineStart.UNDISPATCHED) { editor.clearHistory() }

        assertFalse(clearing.isCompleted)
        gate.complete(Unit)
        replacing.join()
        clearing.join()
        assertEquals(0, editor.undoDepth)
    }

    @Test
    fun anEditStartedWhileTheDataIsReplacedWaitsAndStaysUndoable() = runBlocking {
        editor.assign(0, 10 * minute, LabelClass.STILL)
        val gate = CompletableDeferred<Unit>()
        val replacing = launch(start = CoroutineStart.UNDISPATCHED) { editor.replaceData { gate.await() } }
        val editing = launch(start = CoroutineStart.UNDISPATCHED) { editor.assign(20 * minute, 30 * minute, LabelClass.STILL) }

        assertEquals(1, labels().size)
        gate.complete(Unit)
        replacing.join()
        editing.join()

        assertEquals(1, editor.undoDepth) // only the edit made after the replacement
    }
}
