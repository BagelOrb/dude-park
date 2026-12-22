package com.bagelorb.dudepark.core.labels

import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionActionsTest {
    private fun label(from: Long, to: Long, id: Long, cls: LabelClass = LabelClass.VEHICLE) =
        Label(id, from * 1000, to * 1000, cls, null, 0, 0)

    private val first = label(0, 100, 1)
    private val second = label(150, 300, 2, LabelClass.STILL)
    private val far = label(2000, 2100, 3)
    private val labels = listOf(first, second, far)

    private fun range(from: Long, to: Long) = Selection(from * 1000, to * 1000, SelectionKind.RANGE)

    private fun actions(selection: Selection, playhead: Long? = null, readOnly: Boolean = false) =
        selectionActions(selection, labels, playhead?.times(1000), maxGapMillis = 300_000, readOnly)

    @Test
    fun aRangeCanBeAssignedAndClearedOnlyWhereItOverlapsALabel() {
        assertTrue(actions(range(400, 500)).canAssign)
        assertFalse(actions(range(400, 500)).canClear)
        assertTrue(actions(range(90, 160)).canClear)
        assertFalse(actions(range(400, 405)).canAssign) // under 10 s
    }

    @Test
    fun splitIsOfferedAtTheSelectedLocElseAtThePlayheadOnlyInsideALabel() {
        val loc = Selection(50_000, 50_000, SelectionKind.LOC, 52.0, 5.0)

        assertEquals(50_000L, actions(loc, playhead = 200).splitAtMillis)
        assertEquals(1L, actions(loc).splitLabel?.id)
        assertEquals(200_000L, actions(range(400, 500), playhead = 200).splitAtMillis)
        assertEquals(2L, actions(range(400, 500), playhead = 200).splitLabel?.id)
        assertNull(actions(range(400, 500), playhead = 120).splitAtMillis)
        assertNull(actions(range(400, 500)).splitAtMillis)
        assertNull(actions(range(400, 500), playhead = 5).splitAtMillis) // a part under 10 s
    }

    @Test
    fun mergeIsOfferedOnlyWithAnAdjacentLabel() {
        val inFirst = actions(range(20, 60))
        assertEquals(first, inFirst.selectedLabel)
        assertFalse(inFirst.canMergePrevious)
        assertTrue(inFirst.canMergeNext)

        val inSecond = actions(range(160, 200))
        assertTrue(inSecond.canMergePrevious)
        assertFalse(inSecond.canMergeNext) // the next one is further than the max gap

        val outside = actions(range(120, 200))
        assertNull(outside.selectedLabel)
        assertFalse(outside.canMergePrevious)
        assertFalse(outside.canMergeNext)
    }

    @Test
    fun aParkingMarkNeedsAPlace() {
        assertTrue(actions(Selection(50_000, 50_000, SelectionKind.LOC, 52.0, 5.0)).canMarkParking)
        assertFalse(actions(range(20, 60)).canMarkParking)
    }

    @Test
    fun nothingCanBeEditedWhileReadOnly() {
        val actions = actions(Selection(50_000, 80_000, SelectionKind.STOP, 52.0, 5.0), playhead = 50, readOnly = true)

        assertFalse(actions.editable)
        assertFalse(actions.canAssign)
        assertFalse(actions.canClear)
        assertNull(actions.splitAtMillis)
        assertFalse(actions.canMergeNext)
        assertFalse(actions.canMarkParking)
    }
}
