package com.bagelorb.dudepark.core.actions

import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionActionsTest {
    private val loc = Selection(50_000, 50_000, SelectionKind.LOC, 52.0, 5.0)

    @Test
    fun aParkingMarkNeedsAPlace() {
        assertTrue(selectionActions(loc, readOnly = false).canMarkParking)
        assertFalse(selectionActions(Selection(20_000, 60_000, SelectionKind.RANGE), readOnly = false).canMarkParking)
    }

    @Test
    fun nothingCanBeEditedWhileReadOnly() {
        val actions = selectionActions(loc, readOnly = true)

        assertFalse(actions.editable)
        assertFalse(actions.canMarkParking)
    }
}
