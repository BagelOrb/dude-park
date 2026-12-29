package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.ActivityType.IN_VEHICLE
import com.bagelorb.dudepark.core.model.ActivityType.ON_BICYCLE
import com.bagelorb.dudepark.core.model.ActivityType.ON_FOOT
import com.bagelorb.dudepark.core.model.ActivityType.RUNNING
import com.bagelorb.dudepark.core.model.ActivityType.STILL
import com.bagelorb.dudepark.core.model.ActivityType.TILTING
import com.bagelorb.dudepark.core.model.ActivityType.WALKING
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.detection.activityClass
import com.bagelorb.dudepark.domain.detection.classConfidences
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class ActivityClassTest {
    private val base = Instant.parse("2026-01-01T10:00:00Z")

    private fun estimate(time: Instant, vararg confidences: Pair<ActivityType, Int>) = ActivityEstimate(time, mapOf(*confidences))

    @Test
    fun everyActivityTypeMapsToItsClass() {
        val expected = mapOf(
            IN_VEHICLE to ActivityClass.VEHICLE,
            ON_BICYCLE to ActivityClass.BICYCLE,
            ON_FOOT to ActivityClass.ON_FOOT,
            WALKING to ActivityClass.ON_FOOT,
            RUNNING to ActivityClass.ON_FOOT,
            STILL to ActivityClass.STILL,
            TILTING to null,
            ActivityType.UNKNOWN to null,
        )

        assertEquals(expected, ActivityType.entries.associateWith { it.activityClass() })
    }

    @Test
    fun confidencesAreSummedPerClassSoWalkingAndRunningBeatStill() {
        val estimate = estimate(base, WALKING to 40, RUNNING to 30, STILL to 45)

        assertEquals(ActivityClass.ON_FOOT, estimate.activityClass())
    }

    @Test
    fun walkingAndRunningAreCountedOnceWhenOnFootIsReportedToo() {
        assertEquals(ActivityClass.STILL, estimate(base, ON_FOOT to 30, WALKING to 30, RUNNING to 5, STILL to 45).activityClass())
    }

    @Test
    fun anEstimateThatIsTheSameForEveryClassSaysNothing() {
        val clueless = estimate(
            base, IN_VEHICLE to 10, ON_BICYCLE to 10, ON_FOOT to 10, WALKING to 10, RUNNING to 10, STILL to 10, ActivityType.UNKNOWN to 40,
        )

        assertNull(clueless.activityClass())
    }

    @Test
    fun theClassWithTheHighestSumWins() {
        assertEquals(ActivityClass.STILL, estimate(base, STILL to 60, IN_VEHICLE to 30, ON_BICYCLE to 10).activityClass())
    }

    @Test
    fun tiesBreakVehicleThenBicycleThenOnFootThenStill() {
        fun tied(vararg types: ActivityType) = estimate(base, *types.map { it to 50 }.toTypedArray()).activityClass()

        assertEquals(ActivityClass.VEHICLE, tied(STILL, IN_VEHICLE, WALKING, TILTING))
        assertEquals(ActivityClass.BICYCLE, tied(STILL, ON_BICYCLE, WALKING, TILTING))
        assertEquals(ActivityClass.ON_FOOT, tied(STILL, WALKING, TILTING))
        assertEquals(ActivityClass.STILL, tied(STILL, TILTING))
    }

    @Test
    fun tiltingAndUnknownSayNothingAboutAClass() {
        assertEquals(ActivityClass.STILL, estimate(base, TILTING to 90, STILL to 10).activityClass())
        assertNull(estimate(base, TILTING to 90, ActivityType.UNKNOWN to 10).activityClass())
    }

    @Test
    fun anEmptyOrAllZeroEstimateHasNoClass() {
        assertNull(estimate(base).activityClass())
        assertNull(estimate(base, IN_VEHICLE to 0, STILL to 0).activityClass())
    }

    @Test
    fun theTypesToShowHaveAClassAndSomeConfidenceTheMostConfidentFirst() {
        val estimate = estimate(base, TILTING to 90, STILL to 0, WALKING to 30, IN_VEHICLE to 60, ActivityType.UNKNOWN to 5)

        assertEquals(listOf(IN_VEHICLE to 60, WALKING to 30), estimate.classConfidences())
    }
}
