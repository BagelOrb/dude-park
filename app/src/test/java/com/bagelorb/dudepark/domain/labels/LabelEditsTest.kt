package com.bagelorb.dudepark.domain.labels

import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.LabelClass.BICYCLE
import com.bagelorb.dudepark.core.model.LabelClass.ON_FOOT
import com.bagelorb.dudepark.core.model.LabelClass.STILL
import com.bagelorb.dudepark.core.model.LabelClass.VEHICLE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelEditsTest {
    private val minute = 60_000L
    private val context = EditContext(nowMillis = 9_000_000L, firstFreeId = 100, maxGapMillis = 5 * minute)

    /** A label from minute [from] to minute [to]. */
    private fun label(id: Long, from: Long, to: Long, cls: LabelClass = VEHICLE, note: String? = null) =
        Label(id, from * minute, to * minute, cls, note, createdMillis = 1_000L, updatedMillis = 1_000L)

    private fun apply(labels: List<Label>, diff: LabelDiff?) = checkNotNull(diff).applyTo(labels)

    /** (start, end, class) in minutes, for compact expectations. */
    private fun List<Label>.shape() = map { Triple(it.startMillis / minute, it.endMillis / minute, it.labelClass) }

    @Test
    fun assignOverNoLabelInsertsOneWithTheNextFreeId() {
        val diff = checkNotNull(LabelEdits.assign(emptyList(), 10 * minute, 20 * minute, VEHICLE, "x", context))

        assertEquals(listOf(Label(100, 10 * minute, 20 * minute, VEHICLE, "x", 9_000_000L, 9_000_000L)), diff.inserted)
        assertTrue(diff.deleted.isEmpty() && diff.updated.isEmpty())
    }

    @Test
    fun assignInsideOneLabelOfAnotherClassSplitsIt() {
        val before = listOf(label(1, 0, 60, STILL))

        val after = apply(before, LabelEdits.assign(before, 20 * minute, 30 * minute, VEHICLE, null, context))

        assertEquals(listOf(Triple(0L, 20L, STILL), Triple(20L, 30L, VEHICLE), Triple(30L, 60L, STILL)), after.shape())
        assertEquals(1L, after[0].id) // the left part keeps the id
    }

    @Test
    fun assignSpanningSeveralTrimsTheEndsAndDeletesTheCoveredOnes() {
        val before = listOf(label(1, 0, 20, STILL), label(2, 25, 30, ON_FOOT), label(3, 40, 60, STILL))

        val after = apply(before, LabelEdits.assign(before, 10 * minute, 50 * minute, VEHICLE, null, context))

        assertEquals(listOf(Triple(0L, 10L, STILL), Triple(10L, 50L, VEHICLE), Triple(50L, 60L, STILL)), after.shape())
        assertEquals(listOf(1L, 100L, 3L), after.map { it.id })
    }

    @Test
    fun aRemnantUnderTheMinimumIsDropped() {
        val before = listOf(label(1, 0, 20, STILL))

        val after = apply(before, LabelEdits.assign(before, 0 * minute + 5_000, 15 * minute, VEHICLE, null, context))

        // 5 s remains at the start of the old label: dropped
        assertEquals(listOf(VEHICLE, STILL), after.map { it.labelClass })
        assertEquals(15 * minute, after[1].startMillis)
    }

    @Test
    fun assignJoinsWithTouchingLabelsOfTheSameClassAndNote() {
        val before = listOf(label(1, 0, 10, VEHICLE), label(2, 20, 30, VEHICLE), label(3, 30, 40, VEHICLE, "other"))

        val after = apply(before, LabelEdits.assign(before, 10 * minute, 20 * minute, VEHICLE, null, context))

        assertEquals(listOf(Triple(0L, 30L, VEHICLE), Triple(30L, 40L, VEHICLE)), after.shape())
        assertEquals(1L, after[0].id) // the earliest existing row survives
    }

    @Test
    fun assignDoesNotJoinAcrossAGap() {
        val before = listOf(label(1, 0, 10, VEHICLE))

        val after = apply(before, LabelEdits.assign(before, 11 * minute, 20 * minute, VEHICLE, null, context))

        assertEquals(2, after.size)
    }

    @Test
    fun assigningTheSameClassInsideALabelChangesNothing() {
        val before = listOf(label(1, 0, 60, VEHICLE))

        val diff = checkNotNull(LabelEdits.assign(before, 20 * minute, 30 * minute, VEHICLE, null, context))

        assertTrue(diff.isEmpty)
    }

    @Test
    fun assignOfLessThanTheMinimumIsRefused() {
        assertNull(LabelEdits.assign(emptyList(), 0, 9_999, VEHICLE, null, context))
    }

    @Test
    fun clearOverNoLabelChangesNothing() {
        assertTrue(LabelEdits.clear(listOf(label(1, 0, 10)), 20 * minute, 30 * minute, context).isEmpty)
    }

    @Test
    fun clearInsideOneLabelSplitsItAndJoinsNothing() {
        val before = listOf(label(1, 0, 60))

        val after = apply(before, LabelEdits.clear(before, 20 * minute, 30 * minute, context))

        assertEquals(listOf(Triple(0L, 20L, VEHICLE), Triple(30L, 60L, VEHICLE)), after.shape())
    }

    @Test
    fun clearAcrossSeveralLabelsTrimsAndDeletes() {
        val before = listOf(label(1, 0, 20), label(2, 25, 30, STILL), label(3, 40, 60))

        val after = apply(before, LabelEdits.clear(before, 10 * minute, 50 * minute, context))

        assertEquals(listOf(Triple(0L, 10L, VEHICLE), Triple(50L, 60L, VEHICLE)), after.shape())
        assertEquals(listOf(1L, 3L), after.map { it.id })
    }

    @Test
    fun splitMakesTwoLabelsThatKeepClassAndNoteAndStayApart() {
        val before = listOf(label(1, 0, 60, BICYCLE, "n"))

        val after = apply(before, LabelEdits.split(before, before[0], 25 * minute, context))

        assertEquals(listOf(Triple(0L, 25L, BICYCLE), Triple(25L, 60L, BICYCLE)), after.shape())
        assertEquals(listOf("n", "n"), after.map { it.note })
        assertEquals(listOf(1L, 100L), after.map { it.id })
    }

    @Test
    fun splitIsRefusedWhenAPartWouldBeUnderTheMinimum() {
        val before = listOf(label(1, 0, 60))

        assertNull(LabelEdits.split(before, before[0], 5_000, context))
        assertNull(LabelEdits.split(before, before[0], 60 * minute - 9_999, context))
        assertNull(LabelEdits.split(before, before[0], 70 * minute, context))
    }

    @Test
    fun mergeWithNextSpansBothAndTheGapAndTakesTheLongerOnesClassAndNote() {
        val before = listOf(label(1, 0, 10, STILL, "short"), label(2, 12, 40, VEHICLE, "long"))

        val after = apply(before, LabelEdits.merge(before, before[0], MergeDirection.NEXT, context))

        assertEquals(listOf(Triple(0L, 40L, VEHICLE)), after.shape())
        assertEquals("long", after.single().note)
        assertEquals(2L, after.single().id) // the longer one survives
    }

    @Test
    fun mergeWithPreviousWorksFromTheLaterLabel() {
        val before = listOf(label(1, 0, 30, STILL), label(2, 30, 35, VEHICLE))

        val after = apply(before, LabelEdits.merge(before, before[1], MergeDirection.PREVIOUS, context))

        assertEquals(listOf(Triple(0L, 35L, STILL)), after.shape())
    }

    @Test
    fun mergeIsRefusedAcrossAGapLongerThanMaxGap() {
        val before = listOf(label(1, 0, 10), label(2, 16, 30))

        assertNull(LabelEdits.merge(before, before[0], MergeDirection.NEXT, context))
    }

    @Test
    fun mergeIsRefusedWithoutANeighbour() {
        val before = listOf(label(1, 0, 10))

        assertNull(LabelEdits.merge(before, before[0], MergeDirection.PREVIOUS, context))
    }

    @Test
    fun mergeSkipsNothingItNeverJumpsOverAnotherLabel() {
        val before = listOf(label(1, 0, 10), label(2, 11, 12), label(3, 13, 20))

        val after = apply(before, LabelEdits.merge(before, before[0], MergeDirection.NEXT, context))

        assertEquals(listOf(Triple(0L, 12L, VEHICLE), Triple(13L, 20L, VEHICLE)), after.shape())
    }

    @Test
    fun setClassAndSetNoteUpdateTheRowKeepingItsIdAndStampTheUpdateTime() {
        val one = label(1, 0, 30, STILL)

        val byClass = checkNotNull(LabelEdits.setClass(one, VEHICLE, context).updated.single())
        val byNote = checkNotNull(LabelEdits.setNote(one, "walk", context).updated.single())

        assertEquals(one, byClass.old)
        assertEquals(one.copy(labelClass = VEHICLE, updatedMillis = 9_000_000L), byClass.new)
        assertEquals(one.copy(note = "walk", updatedMillis = 9_000_000L), byNote.new)
    }

    @Test
    fun aBlankNoteIsStoredAsNone() {
        val one = label(1, 0, 30, STILL, "x")

        assertNull(LabelEdits.setNote(one, "  ", context).updated.single().new.note)
    }

    @Test
    fun setClassToTheSameClassChangesNothing() {
        assertTrue(LabelEdits.setClass(label(1, 0, 30, STILL), STILL, context).isEmpty)
    }

    @Test
    fun deleteRemovesTheRow() {
        val one = label(1, 0, 30)

        assertEquals(LabelDiff(deleted = listOf(one)), LabelEdits.delete(one))
    }

    @Test
    fun resizeTrimsNeighboursAndJoinsSameClassOnes() {
        val before = listOf(label(1, 0, 20, STILL), label(2, 30, 40, VEHICLE), label(3, 40, 60, VEHICLE))

        val after = apply(before, LabelEdits.resize(before, before[1], 15 * minute, 45 * minute, context))

        assertEquals(listOf(Triple(0L, 15L, STILL), Triple(15L, 60L, VEHICLE)), after.shape())
        assertEquals(2L, after[1].id) // the earliest id of what was joined
    }

    @Test
    fun resizeToLessThanTheMinimumIsRefused() {
        val before = listOf(label(1, 0, 20))

        assertNull(LabelEdits.resize(before, before[0], 0, 5_000, context))
    }

    @Test
    fun resizeKeepsTheCreationTime() {
        val before = listOf(label(1, 0, 20))

        val after = apply(before, LabelEdits.resize(before, before[0], 0, 30 * minute, context))

        assertEquals(1_000L, after.single().createdMillis)
        assertEquals(9_000_000L, after.single().updatedMillis)
    }

    @Test
    fun theSelectedLabelIsTheOneContainingTheSelectionsStart() {
        val labels = listOf(label(1, 0, 10), label(2, 10, 20))

        assertEquals(2L, LabelEdits.selectedLabel(labels, 10 * minute)?.id)
        assertEquals(1L, LabelEdits.selectedLabel(labels, 10 * minute - 1)?.id)
        assertNull(LabelEdits.selectedLabel(labels, 20 * minute))
    }

    /** STILL 0–30 and 30–60: the two parts of a split, which must stay apart. */
    private val splitPair = listOf(label(1, 0, 30, STILL), label(2, 30, 60, STILL))

    @Test
    fun assignAfterASplitPairJoinsOnlyTheTouchingPartNotTheWholeChain() {
        val after = apply(splitPair, LabelEdits.assign(splitPair, 60 * minute, 70 * minute, STILL, null, context))

        assertEquals(listOf(Triple(0L, 30L, STILL), Triple(30L, 70L, STILL)), after.shape())
    }

    @Test
    fun assigningTheSameClassInsideOnePartOfASplitPairChangesNothing() {
        assertTrue(checkNotNull(LabelEdits.assign(splitPair, 40 * minute, 50 * minute, STILL, null, context)).isEmpty)
        assertTrue(checkNotNull(LabelEdits.assign(splitPair, 30 * minute, 50 * minute, STILL, null, context)).isEmpty) // from the split boundary
    }

    @Test
    fun extendingFromInsideOnePartDoesNotAbsorbItsSplitTwin() {
        val after = apply(splitPair, LabelEdits.assign(splitPair, 40 * minute, 70 * minute, STILL, null, context))

        assertEquals(listOf(Triple(0L, 30L, STILL), Triple(30L, 70L, STILL)), after.shape())
    }

    @Test
    fun resizingTheOuterEdgeOfASplitPartDoesNotReJoinItsTwin() {
        val after = apply(splitPair, LabelEdits.resize(splitPair, splitPair[1], 30 * minute, 50 * minute, context))

        assertEquals(listOf(Triple(0L, 30L, STILL), Triple(30L, 50L, STILL)), after.shape())
    }

    @Test
    fun assigningTheSameClassNearTheStartOfALabelErasesNothing() {
        val before = listOf(label(1, 0, 60, STILL))

        val diff = checkNotNull(LabelEdits.assign(before, 5_000, 30 * minute, STILL, null, context))

        assertTrue(diff.isEmpty)
    }

    @Test
    fun extendingALabelFromNearItsStartKeepsItsStart() {
        val before = listOf(label(1, 0, 60, STILL))

        val after = apply(before, LabelEdits.assign(before, 5_000, 70 * minute, STILL, null, context))

        assertEquals(listOf(Triple(0L, 70L, STILL)), after.shape())
        assertEquals(0L, after.single().startMillis)
    }

    @Test
    fun extendingALabelBackwardsFromNearItsEndKeepsItsEnd() {
        val before = listOf(label(1, 10, 60, STILL))

        val after = apply(before, LabelEdits.assign(before, 0, 60 * minute - 5_000, STILL, null, context))

        assertEquals(listOf(0L to 60 * minute), after.map { it.startMillis to it.endMillis })
    }

    @Test
    fun mergeAcrossAGapOfExactlyMaxGapIsAllowed() {
        val before = listOf(label(1, 0, 10), label(2, 15, 30))

        assertEquals(listOf(Triple(0L, 30L, VEHICLE)), apply(before, LabelEdits.merge(before, before[0], MergeDirection.NEXT, context)).shape())
    }

    @Test
    fun splitLeavingExactlyTheMinimumOnEitherSideIsAllowed() {
        val before = listOf(label(1, 0, 60))

        assertEquals(2, apply(before, LabelEdits.split(before, before[0], 10_000, context)).size)
        assertEquals(2, apply(before, LabelEdits.split(before, before[0], 60 * minute - 10_000, context)).size)
    }

    @Test
    fun resizingAnEdgeToExactlyTouchASameClassNeighbourJoinsThem() {
        val before = listOf(label(1, 0, 10), label(2, 20, 30), label(3, 40, 50))

        val fromStart = apply(before, LabelEdits.resize(before, before[1], 10 * minute, 30 * minute, context))
        val fromEnd = apply(before, LabelEdits.resize(before, before[1], 20 * minute, 40 * minute, context))

        assertEquals(listOf(Triple(0L, 30L, VEHICLE), Triple(40L, 50L, VEHICLE)), fromStart.shape())
        assertEquals(listOf(Triple(0L, 10L, VEHICLE), Triple(20L, 50L, VEHICLE)), fromEnd.shape())
    }
}
