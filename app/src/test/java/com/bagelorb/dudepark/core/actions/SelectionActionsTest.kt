package com.bagelorb.dudepark.core.actions

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import com.bagelorb.dudepark.core.track.TrackLog
import com.bagelorb.dudepark.core.track.analyseTrack
import com.bagelorb.dudepark.core.track.tuningOf
import com.bagelorb.dudepark.domain.classification.PeriodEdits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class SelectionActionsTest {
    private val loc = Selection(50_000, 50_000, SelectionKind.LOC, 52.0, 5.0)

    @Test
    fun aParkingMarkNeedsAPlace() {
        assertTrue(selectionActions(loc, readOnly = false, track = null).canMarkParking)
        assertFalse(selectionActions(Selection(20_000, 60_000, SelectionKind.RANGE), readOnly = false, track = null).canMarkParking)
    }

    @Test
    fun nothingCanBeEditedWhileReadOnly() {
        val actions = selectionActions(loc, readOnly = true, track = null)

        assertFalse(actions.editable)
        assertFalse(actions.canMarkParking)
    }
    /** Ten minutes of walking and ten of riding, each a loc a minute. */
    private val log = SimulatedLog().walk(10).drive(10)
    private val track = analyseTrack(
        TrackLog(null, TimeFilter.All, TimeWindow(null, null), log.locs, log.estimates), tuningOf(Settings.defaults(testSettingsSpec)),
    )
    private val walk = track.periods.first()
    private val drive = track.periods.last()

    private fun edits(selection: Selection, readOnly: Boolean = false) = selectionActions(selection, readOnly, track).period

    @Test
    fun aTappedLineOffersThePeriodThatWasTappedNotTheWholeMove() {
        val move = Selection(walk.startMillis, drive.endMillis, SelectionKind.MOVE)

        assertEquals(PeriodEdits(walk, listOf(ActivityClass.VEHICLE), false), edits(move.copy(tappedMillis = walk.startMillis + 30_000)))
        assertEquals(PeriodEdits(drive, listOf(ActivityClass.ON_FOOT), false), edits(move.copy(tappedMillis = drive.endMillis - 30_000)))
        assertNull(edits(move))
    }

    @Test
    fun aLocWhereTwoPeriodsMeetOffersTheOneOfItsOwnClass() {
        val change = drive.startMillis
        val own = track.points.single { it.point.time.toEpochMilli() == change }.activityClass

        assertEquals(own, edits(Selection(change, change, SelectionKind.LOC, 52.0, 5.0))?.period?.activityClass)
    }

    @Test
    fun aPeriodCantBeMergedWhileReadOnly() =
        assertNull(edits(Selection(walk.startMillis, walk.startMillis, SelectionKind.LOC), readOnly = true))
}
