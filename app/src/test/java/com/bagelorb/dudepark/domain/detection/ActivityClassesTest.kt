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
import com.bagelorb.dudepark.domain.detection.activityClass
import com.bagelorb.dudepark.domain.detection.intervalClass
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class ActivityClassTest {
    private val base = Instant.parse("2026-01-01T10:00:00Z")
    private val maxAge = Duration.ofMinutes(2)

    private fun at(minute: Int, second: Int = 0) = base.plusSeconds(minute * 60L + second)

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
            TILTING to ActivityClass.UNKNOWN,
            ActivityType.UNKNOWN to ActivityClass.UNKNOWN,
        )

        assertEquals(expected, ActivityType.entries.associateWith { it.activityClass() })
    }

    @Test
    fun confidencesAreSummedPerClassSoWalkingAndRunningBeatStill() {
        val estimate = estimate(base, WALKING to 40, RUNNING to 30, STILL to 45)

        assertEquals(ActivityClass.ON_FOOT, estimate.activityClass())
    }

    @Test
    fun theClassWithTheHighestSumWins() {
        assertEquals(ActivityClass.STILL, estimate(base, STILL to 60, IN_VEHICLE to 30, ON_BICYCLE to 10).activityClass())
    }

    @Test
    fun tiesBreakVehicleThenBicycleThenOnFootThenStillThenUnknown() {
        fun tied(vararg types: ActivityType) = estimate(base, *types.map { it to 50 }.toTypedArray()).activityClass()

        assertEquals(ActivityClass.VEHICLE, tied(STILL, IN_VEHICLE, ON_BICYCLE, WALKING, TILTING))
        assertEquals(ActivityClass.BICYCLE, tied(STILL, ON_BICYCLE, WALKING, TILTING))
        assertEquals(ActivityClass.ON_FOOT, tied(STILL, WALKING, TILTING))
        assertEquals(ActivityClass.STILL, tied(STILL, TILTING))
    }

    @Test
    fun anEmptyEstimateIsUnknown() {
        assertEquals(ActivityClass.UNKNOWN, estimate(base).activityClass())
    }

    @Test
    fun anAllZeroEstimateIsUnknown() {
        assertEquals(ActivityClass.UNKNOWN, estimate(base, IN_VEHICLE to 0, STILL to 0).activityClass())
    }

    @Test
    fun anEstimateIsValidUntilTheNextOneSoTheLaterClassOnlyGetsItsOwnTime() {
        val estimates = listOf(estimate(at(0), STILL to 90), estimate(at(1), IN_VEHICLE to 90))

        // Still is valid 0:00–1:00 (60 s) and Vehicle from 1:00, so in 0:00–1:30 Still has 60 s and Vehicle 30 s.
        assertEquals(ActivityClass.STILL, intervalClass(at(0), at(1, 30), estimates, maxAge))
        assertEquals(ActivityClass.VEHICLE, intervalClass(at(0), at(2), estimates, maxAge, exclude = setOf(ActivityClass.STILL)))
    }

    @Test
    fun anEstimateIsValidAtMostTheMaxAgeWhenNoLaterEstimateFollows() {
        val estimates = listOf(estimate(at(0), IN_VEHICLE to 90), estimate(at(10), STILL to 90))

        // Vehicle counts 2 min (0:00–2:00), Still 1 min (10:00–11:00 in interval), so Vehicle wins.
        assertEquals(ActivityClass.VEHICLE, intervalClass(at(0), at(11), estimates, maxAge))
    }

    @Test
    fun timeBeforeAndAfterTheIntervalIsClippedAway() {
        val estimates = listOf(estimate(at(0), IN_VEHICLE to 90), estimate(at(1), STILL to 90))

        // Vehicle runs 0:00–1:00, but only 0:50–1:00 (10 s) is inside; Still has 1:00–1:40 (40 s).
        assertEquals(ActivityClass.STILL, intervalClass(at(0, 50), at(1, 40), estimates, maxAge))
    }

    @Test
    fun anEstimateBeforeTheIntervalStillCoversItsStartWithinTheMaxAge() {
        val estimates = listOf(estimate(at(0), ON_BICYCLE to 90))

        assertEquals(ActivityClass.BICYCLE, intervalClass(at(1), at(1, 30), estimates, maxAge))
    }

    @Test
    fun equalTimeInTwoClassesBreaksTheTieByClassOrder() {
        val estimates = listOf(estimate(at(0), STILL to 90), estimate(at(1), WALKING to 90), estimate(at(2), IN_VEHICLE to 90))

        // Still 60 s, On foot 60 s, Vehicle 60 s: Vehicle wins; without it On foot beats Still.
        assertEquals(ActivityClass.VEHICLE, intervalClass(at(0), at(3), estimates, maxAge))
        assertEquals(ActivityClass.ON_FOOT, intervalClass(at(0), at(2), estimates, maxAge))
    }

    @Test
    fun anIntervalWithoutCoverageIsUnknown() {
        val estimates = listOf(estimate(at(0), IN_VEHICLE to 90))

        assertEquals(ActivityClass.UNKNOWN, intervalClass(at(5), at(6), estimates, maxAge))
        assertEquals(ActivityClass.UNKNOWN, intervalClass(at(0), at(1), emptyList(), maxAge))
    }

    @Test
    fun excludedClassesDoNotCountEvenWhenTheyCoverMostOfTheInterval() {
        val estimates = listOf(estimate(at(0), STILL to 90), estimate(at(1), TILTING to 90), estimate(at(1, 50), WALKING to 90))

        assertEquals(ActivityClass.STILL, intervalClass(at(0), at(2), estimates, maxAge))
        assertEquals(ActivityClass.ON_FOOT, intervalClass(at(0), at(2), estimates, maxAge, exclude = setOf(ActivityClass.STILL, ActivityClass.UNKNOWN)))
    }

    @Test
    fun whenNothingRemainsAfterTheExcludeSetTheClassIsUnknown() {
        val estimates = listOf(estimate(at(0), STILL to 90))

        assertEquals(ActivityClass.UNKNOWN, intervalClass(at(0), at(1), estimates, maxAge, exclude = setOf(ActivityClass.STILL, ActivityClass.UNKNOWN)))
    }

    @Test
    fun estimatesGivenOutOfOrderAreSorted() {
        val estimates = listOf(estimate(at(1), IN_VEHICLE to 90), estimate(at(0), STILL to 90))

        assertEquals(ActivityClass.STILL, intervalClass(at(0), at(1, 30), estimates, maxAge))
    }
}
