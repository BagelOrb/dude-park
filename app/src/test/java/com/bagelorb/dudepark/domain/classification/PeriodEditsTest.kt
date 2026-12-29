package com.bagelorb.dudepark.domain.classification

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityClass.BICYCLE
import com.bagelorb.dudepark.core.model.ActivityClass.ON_FOOT
import com.bagelorb.dudepark.core.model.ActivityClass.VEHICLE
import com.bagelorb.dudepark.core.model.ClassCorrection
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

/** Which periods can be merged, and what a correction makes of the periods. */
@Category(TestKind.Logic::class)
class PeriodEditsTest {
    private val walk = ActivityPeriod(0, 10, ON_FOOT)
    private val ride = ActivityPeriod(10, 20, BICYCLE)
    private val drive = ActivityPeriod(20, 30, VEHICLE)

    private fun correction(from: Long, to: Long, activityClass: ActivityClass, id: Long = 1) = ClassCorrection(id, from, to, activityClass, id)

    @Test
    fun aPeriodMergesIntoTheOnesItTouches() {
        assertEquals(PeriodEdits(ride, listOf(ON_FOOT, VEHICLE), isMerged = false), periodEdits(ride, listOf(walk, ride, drive), emptyList()))
        assertEquals(listOf(BICYCLE), periodEdits(drive, listOf(walk, ride, drive), emptyList())?.mergeInto)
    }

    @Test
    fun betweenTwoOfOneClassThereIsOneMergeThatJoinsAllThree() {
        val before = walk.copy(activityClass = VEHICLE)

        assertEquals(listOf(VEHICLE), periodEdits(ride, listOf(before, ride, drive), emptyList())?.mergeInto)
    }

    @Test
    fun aPeriodAcrossAnUntrackedGapIsNoNeighbour() {
        val later = drive.copy(startMillis = 25)

        assertNull(periodEdits(ride, listOf(ride, later), emptyList()))
    }

    @Test
    fun aPeriodThatIsGoneAllowsNothing() = assertNull(periodEdits(ride, listOf(walk, drive), emptyList()))

    @Test
    fun onlyAPeriodWithACorrectionInItIsMerged() {
        val merged = drive.copy(startMillis = 10)
        val corrections = listOf(correction(10, 20, VEHICLE))

        assertEquals(true, periodEdits(merged, listOf(walk, merged), corrections)?.isMerged)
        assertEquals(false, periodEdits(walk, listOf(walk, merged), corrections)?.isMerged)
    }
}
