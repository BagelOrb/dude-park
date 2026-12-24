package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

/** The Activity column: one stacked bar per estimate. */
class EstimateBarsTest {
    private val base = Instant.parse("2026-03-10T12:00:00Z")
    private val maxAge = Duration.ofMinutes(2)

    private fun at(minute: Long, vararg confidences: Pair<ActivityType, Int>) = ActivityEstimate(base.plusSeconds(minute * 60), confidences.toMap())

    private fun millis(minute: Long) = base.plusSeconds(minute * 60).toEpochMilli()

    private fun segments(estimate: ActivityEstimate) = estimateBars(listOf(estimate), maxAge).single().segments.map { Triple(it.activityClass, it.from, it.to) }

    @Test
    fun aBarRunsFromItsEstimateToTheNextOne() {
        val bars = estimateBars(listOf(at(0, ActivityType.STILL to 90), at(1, ActivityType.STILL to 90)), maxAge)

        assertEquals(millis(0) to millis(1), bars[0].startMillis to bars[0].endMillis)
    }

    @Test
    fun aBarIsCutAtTheMaxAgeSoGapsStayEmpty() {
        val bars = estimateBars(listOf(at(0, ActivityType.STILL to 90), at(10, ActivityType.STILL to 90)), maxAge)

        assertEquals(millis(2), bars[0].endMillis)
        assertEquals(millis(12), bars[1].endMillis)
    }

    @Test
    fun estimatesAreSortedByTime() {
        val bars = estimateBars(listOf(at(1, ActivityType.STILL to 90), at(0, ActivityType.IN_VEHICLE to 90)), maxAge)

        assertEquals(listOf(millis(0), millis(1)), bars.map { it.startMillis })
    }

    @Test
    fun segmentsAreNormalisedToTheBarWidthAndSumTheTypesOfAClass() {
        val estimate = at(0, ActivityType.IN_VEHICLE to 30, ActivityType.WALKING to 20, ActivityType.RUNNING to 10, ActivityType.STILL to 40)

        assertEquals(
            listOf(
                Triple(ActivityClass.VEHICLE, 0f, 0.3f),
                Triple(ActivityClass.ON_FOOT, 0.3f, 0.6f),
                Triple(ActivityClass.STILL, 0.6f, 1f),
            ),
            segments(estimate),
        )
    }

    @Test
    fun segmentsFollowTheFixedClassOrderWhateverTheConfidences() {
        val estimate = at(0, ActivityType.UNKNOWN to 10, ActivityType.STILL to 20, ActivityType.ON_FOOT to 30, ActivityType.ON_BICYCLE to 20, ActivityType.IN_VEHICLE to 20)

        assertEquals(
            listOf(ActivityClass.VEHICLE, ActivityClass.BICYCLE, ActivityClass.ON_FOOT, ActivityClass.STILL),
            segments(estimate).map { it.first },
        )
    }

    @Test
    fun tiltingAndUnknownHaveNoSegmentAndTheBarScalesToTheFourClasses() {
        val estimate = at(0, ActivityType.STILL to 40, ActivityType.IN_VEHICLE to 10, ActivityType.TILTING to 25, ActivityType.UNKNOWN to 25)

        assertEquals(listOf(Triple(ActivityClass.VEHICLE, 0f, 0.2f), Triple(ActivityClass.STILL, 0.2f, 1f)), segments(estimate))
    }

    @Test
    fun anEstimateWithoutAnyOfTheFourClassesHasNoBarButStillEndsTheOneBefore() {
        val bars = estimateBars(
            listOf(at(0, ActivityType.STILL to 90), at(1, ActivityType.TILTING to 90), at(2), at(3, ActivityType.STILL to 0)),
            maxAge,
        )

        assertEquals(listOf(millis(0) to millis(1)), bars.map { it.startMillis to it.endMillis })
    }

    @Test
    fun theVisibleCullKeepsOnlyBarsOverlappingTheSpan() {
        val bars = estimateBars((0L..10L).map { at(it, ActivityType.STILL to 90) }, maxAge)

        val visible = bars.visibleIn(millis(3) + 30_000, millis(5))

        assertEquals(listOf(millis(3), millis(4)), visible.map { it.startMillis })
    }

    @Test
    fun theVisibleCullOfNothingIsNothing() {
        assertEquals(emptyList<EstimateBar>(), emptyList<EstimateBar>().visibleIn(0, 1000))
    }
}
