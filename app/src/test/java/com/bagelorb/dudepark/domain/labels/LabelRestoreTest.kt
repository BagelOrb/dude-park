package com.bagelorb.dudepark.domain.labels

import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import org.junit.Assert.assertEquals
import org.junit.Test

class LabelRestoreTest {
    private val s = 1_000L

    private fun label(from: Long, to: Long, cls: LabelClass = LabelClass.VEHICLE) = Label(7, from * s, to * s, cls, "n", 11, 22)

    private fun List<Label>.spans() = map { it.startMillis / s to it.endMillis / s }

    @Test
    fun aBackupLabelAwayFromLiveOnesIsAddedWholeWithAFreshId() {
        val added = LabelRestore.piecesToAdd(listOf(label(0, 100)), listOf(label(200, 300)))

        assertEquals(listOf(label(200, 300).copy(id = 0)), added)
    }

    @Test
    fun aBackupLabelOverlappingALiveOneIsClippedToTheUncoveredTime() {
        val added = LabelRestore.piecesToAdd(listOf(label(100, 200, LabelClass.STILL)), listOf(label(50, 150)))

        assertEquals(listOf(50L to 100L), added.spans())
    }

    @Test
    fun aLiveLabelInsideABackupLabelSplitsItIntoTwoPieces() {
        val added = LabelRestore.piecesToAdd(listOf(label(100, 200)), listOf(label(0, 300)))

        assertEquals(listOf(0L to 100L, 200L to 300L), added.spans())
    }

    @Test
    fun aCoveredBackupLabelAndPiecesUnderTheMinimumAreDropped() {
        val added = LabelRestore.piecesToAdd(listOf(label(0, 100), label(105, 200)), listOf(label(10, 90), label(95, 110)))

        assertEquals(emptyList<Label>(), added) // second one: 100–105 is 5 s
    }
}
