package com.bagelorb.dudepark.feature.tracking

import com.bagelorb.dudepark.core.location.Poll
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

/** With the default settings: a loc each minute, or each two minutes where nothing is expected to change. */
@Category(TestKind.Logic::class)
class PollPlanTest {
    private val start = Instant.parse("2026-01-01T10:00:00Z")
    private val plan = PollPlan(pollRulesOf(testSettingsRepository().settings.value, Duration.ofMinutes(1)))
    private val dense = Poll(60_000)
    private val sparse = Poll(120_000, minIntervalMillis = 60_000, isUrgent = false)

    private fun loc(minute: Int, eastMeters: Double, accuracyMeters: Float = 5f, metersPerSecond: Float? = null) =
        plan.onLoc(aLoc(longitude = SimulatedLog.longitudeOf(eastMeters), accuracyMeters = accuracyMeters, time = at(minute)).copy(speedMetersPerSecond = metersPerSecond))

    private fun estimate(minute: Int, type: ActivityType, confidence: Int = 90) = plan.onEstimate(ActivityEstimate(at(minute), mapOf(type to confidence)))

    private fun at(minute: Int) = start + Duration.ofMinutes(minute.toLong())

    /** On foot at 80 m a minute, with an estimate each minute. */
    private fun walk(minutes: IntRange) = minutes.forEach {
        estimate(it, ActivityType.ON_FOOT)
        loc(it, it * 80.0)
    }

    @Test
    fun fastTravelIsSparseFromTheSecondFastMoveOnAlsoWithoutEstimates() {
        loc(0, 0.0)
        loc(1, 1_800.0)
        assertEquals("one loc can be far off", dense, plan.poll)
        loc(2, 3_600.0)

        assertEquals(sparse, plan.poll)
    }

    @Test
    fun aSlowerMoveEndsFastTravel() {
        (0..3).forEach { loc(it, it * 1_800.0) }
        loc(5, 6_500.0)

        assertEquals(dense, plan.poll)
    }

    @Test
    fun aPhoneThatSaysItGoesSlowerIsBelieved() {
        (0..3).forEach { loc(it, it * 1_800.0, metersPerSecond = 5f) }

        assertEquals(dense, plan.poll)
    }

    // The place of the parking is only as good as the last loc before it.
    @Test
    fun aRideAtANormalSpeedStaysDenseHoweverSureTheEstimatesAre() {
        (0..30).forEach {
            estimate(it, ActivityType.IN_VEHICLE)
            loc(it, it * 700.0)
            assertEquals(dense, plan.poll)
        }
    }

    @Test
    fun aWalkIsSparseOnceItHasGoneOnForAWhile() {
        walk(0..4)
        assertEquals(dense, plan.poll)
        walk(5..5)

        assertEquals(sparse, plan.poll)
    }

    @Test
    fun aWalkWithoutEstimatesStaysDense() {
        (0..30).forEach { loc(it, it * 80.0) }

        assertEquals(dense, plan.poll)
    }

    @Test
    fun anotherClassAsksForALocAtOnceAndIsWatchedForAWhile() {
        walk(0..6)
        estimate(7, ActivityType.ON_BICYCLE)
        assertEquals(dense, plan.poll)
        estimate(8, ActivityType.ON_FOOT)
        loc(8, 640.0)

        assertEquals(dense, plan.poll)
    }

    @Test
    fun stayingNeedsNoGpsWhileEstimatesComeInThatCanTellOfLeaving() {
        (0..6).forEach {
            estimate(it, ActivityType.UNKNOWN)
            loc(it, 10.0 * (it % 2))
        }
        assertEquals(sparse.copy(needsGps = false), plan.poll)
        loc(9, 0.0)

        assertEquals(sparse, plan.poll)
    }

    @Test
    fun aLocElsewhereOrTooCoarseToTellEndsStaying() {
        (0..6).forEach { loc(it, 0.0) }
        assertEquals(sparse, plan.poll)
        loc(8, 0.0, accuracyMeters = 400f)
        assertEquals(dense, plan.poll)
        loc(9, 0.0)
        assertEquals("it was only coarse", sparse, plan.poll)
        loc(11, 300.0)

        assertEquals(dense, plan.poll)
    }

    @Test
    fun anEstimateNoticesThatNoLocsComeInAnyMore() {
        (0..6).forEach {
            estimate(it, ActivityType.UNKNOWN)
            loc(it, 0.0)
        }
        estimate(10, ActivityType.UNKNOWN)
        assertEquals(sparse.copy(needsGps = false), plan.poll)
        estimate(11, ActivityType.UNKNOWN)

        assertEquals(dense, plan.poll)
    }
}
