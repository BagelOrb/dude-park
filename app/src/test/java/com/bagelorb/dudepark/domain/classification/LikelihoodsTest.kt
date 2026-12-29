package com.bagelorb.dudepark.domain.classification

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.testing.TestKind
import java.time.Instant
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** Each formula of docs/specs/activity-classification.md at a point worked out apart from the code. Order: Still, On foot, Bicycle, Vehicle. */
@Category(TestKind.Logic::class)
class LikelihoodsTest {
    private val settings = testClassification.copy(
        stillSpeedSpreadMetersPerSecond = 3.0,
        onFoot = ClassSpeed(1.0, 3.0, 0.5),
        bicycle = ClassSpeed(5.0, 3.0, 0.1),
        vehicle = ClassSpeed(12.0, 3.0, 0.0),
        outlierFraction = 0.1,
        maxSpeedMetersPerSecond = 10.0,
    )

    @Test
    fun theLikelihoodOfASpeedMixesStandingStillMovingAndNonsense() {
        val logs = logSpeedLikelihoods(speed = 3.0, speedSigma = 4.0, settings = settings)

        assertArrayEquals(doubleArrayOf(-2.0405219735504128, -2.271815944412158, -2.5052418340445715, -3.720947026730426), logs, 1e-9)
    }

    @Test
    fun aSpeedTooHighForAClassCostsABoundedAmount() {
        val logs = logSpeedLikelihoods(speed = 1e6, speedSigma = 0.0, settings = settings)

        // Nothing but the outlier term o / v_max = 0.01 is left.
        assertArrayEquals(DoubleArray(3) { -4.605170185988091 }, logs.copyOf(3), 1e-9)
    }

    @Test
    fun noSpeedIsTooHighForAVehicle() {
        fun vehicleAt(speed: Double) = logSpeedLikelihoods(speed, speedSigma = 4.0, settings = settings)[3]

        // ln(0.9 / (5 √(2π)) + 0.01), the height at its typical speed of 12.
        assertEquals(-2.5033605548386286, vehicleAt(12.0), 1e-9)
        assertEquals(vehicleAt(12.0), vehicleAt(44.0), 1e-9)
        assertEquals(vehicleAt(12.0), vehicleAt(1e6), 1e-9)
    }

    @Test
    fun extremeSettingsStayFinite() {
        val extreme = settings.copy(outlierFraction = 0.001, onFoot = ClassSpeed(1.0, 0.1, 0.0), stillSpeedSpreadMetersPerSecond = 0.03)

        val logs = logSpeedLikelihoods(speed = 0.0, speedSigma = 0.0, settings = extreme)

        assertTrue(logs.all { it.isFinite() })
    }

    @Test
    fun anEstimateIsTheShareOfEachClassOverTheFourWithAFloor() {
        val estimate = estimateOf(
            ActivityType.IN_VEHICLE to 60,
            ActivityType.ON_FOOT to 30,
            ActivityType.WALKING to 25,
            ActivityType.RUNNING to 5,
            ActivityType.TILTING to 10,
        )

        val logs = logEstimateLikelihoods(estimate, floor = 0.1)!!

        assertArrayEquals(doubleArrayOf(-2.6390573296152584, -1.1727202608218315, -2.6390573296152584, -0.6021754023542187), logs, 1e-9)
    }

    @Test
    fun anEstimateThatSaysNothingAboutTheFourClassesIsNoEvidence() {
        assertNull(logEstimateLikelihoods(estimateOf(ActivityType.TILTING to 100), floor = 0.05))
        assertNull(logEstimateLikelihoods(estimateOf(ActivityType.UNKNOWN to 40, ActivityType.STILL to 0), floor = 0.05))
        assertNull(logEstimateLikelihoods(estimateOf(), floor = 0.05))
        assertNull(logEstimateLikelihoods(estimateOf(*CLUELESS.toList().toTypedArray()), floor = 0.05))
    }

    @Test
    fun sharesAreTheSoftmaxOfTheScores() {
        val shares = ClassScores(doubleArrayOf(-1000.0, -1000.0 + Math.log(2.0), -1000.0 + Math.log(5.0), -5000.0)).shares()

        assertEquals(listOf(0.125, 0.25, 0.625, 0.0), CLASSES.map { Math.round(shares.getValue(it) * 1000) / 1000.0 })
    }

    @Test
    fun aChangeOfClassIsLikelierTheLongerTheTimeBetween() {
        val steps = Transitions(testClassification)

        val still = steps.logFrom(0, seconds = 1200.0)
        val vehicle = steps.logFrom(3, seconds = 1200.0)

        assertArrayEquals(doubleArrayOf(-0.6426259804912114, -1.8449695065069724, -1.8449695065069724, -1.8449695065069724), still, 1e-9)
        // Staying is as likely as for any class; going straight to the bicycle is a fiftieth as likely as another change.
        assertArrayEquals(doubleArrayOf(-1.4494547292519762, -1.4494547292519762, -5.361477734680122, -0.6426259804912114), vehicle, 1e-9)
    }

    private fun estimateOf(vararg confidences: Pair<ActivityType, Int>) = ActivityEstimate(Instant.EPOCH, confidences.toMap())
}
