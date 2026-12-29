package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class StatisticsTest {
    @Test
    fun sigmaIsTheAccuracyDividedByTheRayleighFactorOf1Point510() {
        // Worked by hand: sqrt(2 ln(1 / 0.32)) = sqrt(2 × 1.13943) = 1.50960, rounded to 1.510.
        assertEquals(10.0 / 1.510, sigmaFromAccuracy(10.0), 1e-9)
    }

    @Test
    fun sigmaScalesLinearlyWithTheAccuracy() {
        assertEquals(2 * sigmaFromAccuracy(5.0), sigmaFromAccuracy(10.0), 1e-9)
    }

    @Test
    fun theCriticalValueAt5PercentIs5Point991() {
        assertEquals(5.991, chiSquare2Critical(0.05), 1e-3)
    }

    @Test
    fun theCriticalValueAt1PercentIs9Point210() {
        assertEquals(9.210, chiSquare2Critical(0.01), 1e-3)
    }

    private fun accuracies(limit: Float, vararg accuracy: Float?) =
        filterInaccurate(accuracy.map { aLoc(accuracyMeters = it) }, limit).map { it.accuracyMeters }

    @Test
    fun filterKeepsALocExactlyAtTheLimitAndDropsOneJustAbove() {
        assertEquals(listOf<Float?>(50f), accuracies(50f, 50f, 50.1f))
    }

    @Test
    fun filterDropsLocsWithoutAccuracyOrWithAccuracyZeroOrBelow() {
        assertEquals(listOf<Float?>(1f), accuracies(50f, null, 0f, -3f, 1f))
    }

    @Test
    fun filterWithoutALimitKeepsEveryLoc() {
        val locs = listOf(aLoc(accuracyMeters = null), aLoc(accuracyMeters = 0f), aLoc(accuracyMeters = 400f))

        assertEquals(locs, filterInaccurate(locs, null))
    }
}
