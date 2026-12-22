package com.bagelorb.dudepark.domain.labels

import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.LabelClass.STILL
import com.bagelorb.dudepark.core.model.LabelClass.VEHICLE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveBoundaryTest {
    private val minute = 60_000L
    private val context = EditContext(nowMillis = 9_000_000L, firstFreeId = 100, maxGapMillis = 5 * minute)

    private fun label(id: Long, from: Long, to: Long, cls: LabelClass = VEHICLE) =
        Label(id, from * minute, to * minute, cls, null, 1_000L, 1_000L)

    @Test
    fun theBoundaryOfTwoSplitPartsMovesAndTheSplitStays() {
        val before = listOf(label(1, 0, 10), label(2, 10, 30))

        val diff = checkNotNull(LabelEdits.moveBoundary(before, before[0], before[1], 20 * minute, context))
        val after = diff.applyTo(before)

        assertEquals(listOf(1L, 2L), after.map { it.id })
        assertEquals(listOf(0L, 20 * minute), after.map { it.startMillis })
        assertEquals(listOf(20 * minute, 30 * minute), after.map { it.endMillis })
        assertEquals(listOf(9_000_000L, 9_000_000L), after.map { it.updatedMillis })
        assertTrue(diff.inserted.isEmpty() && diff.deleted.isEmpty())
    }

    @Test
    fun itAlsoMovesBetweenDifferentClasses() {
        val before = listOf(label(1, 0, 10, STILL), label(2, 10, 30))

        val after = checkNotNull(LabelEdits.moveBoundary(before, before[0], before[1], 5 * minute, context)).applyTo(before)

        assertEquals(listOf(STILL, VEHICLE), after.map { it.labelClass })
        assertEquals(listOf(5 * minute, 30 * minute), after.map { it.endMillis })
    }

    @Test
    fun aPartUnderTheMinimumIsRefused() {
        val before = listOf(label(1, 0, 10), label(2, 10, 30))

        assertNull(LabelEdits.moveBoundary(before, before[0], before[1], 9_999, context))
        assertNull(LabelEdits.moveBoundary(before, before[0], before[1], 30 * minute - 9_999, context))
    }

    @Test
    fun labelsThatDoNotTouchHaveNoBoundary() {
        val before = listOf(label(1, 0, 10), label(2, 11, 30))

        assertNull(LabelEdits.moveBoundary(before, before[0], before[1], 20 * minute, context))
    }

    @Test
    fun movingToWhereItIsChangesNothing() {
        val before = listOf(label(1, 0, 10), label(2, 10, 30))

        assertTrue(checkNotNull(LabelEdits.moveBoundary(before, before[0], before[1], 10 * minute, context)).isEmpty)
    }
}
