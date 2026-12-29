package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.testing.TestKind
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

/** The time in which each estimate counts. */
@Category(TestKind.Logic::class)
class EstimateSpansTest {
    private val base = Instant.parse("2026-03-10T12:00:00Z")
    private val maxAge = Duration.ofMinutes(2)

    private fun at(minute: Long, vararg confidences: Pair<ActivityType, Int>) = ActivityEstimate(base.plusSeconds(minute * 60), confidences.toMap())

    private fun millis(minute: Long) = base.plusSeconds(minute * 60).toEpochMilli()

    @Test
    fun aSpanRunsFromItsEstimateToTheNextOne() {
        val spans = estimateSpans(listOf(at(0, ActivityType.STILL to 90), at(1, ActivityType.STILL to 90)), maxAge)

        assertEquals(millis(0) to millis(1), spans[0].startMillis to spans[0].endMillis)
    }

    @Test
    fun aSpanIsCutAtTheMaxAge() {
        val spans = estimateSpans(listOf(at(0, ActivityType.STILL to 90), at(10, ActivityType.STILL to 90)), maxAge)

        assertEquals(millis(2), spans[0].endMillis)
        assertEquals(millis(12), spans[1].endMillis)
    }

    @Test
    fun estimatesAreSortedByTime() {
        val spans = estimateSpans(listOf(at(1, ActivityType.STILL to 90), at(0, ActivityType.IN_VEHICLE to 90)), maxAge)

        assertEquals(listOf(millis(0), millis(1)), spans.map { it.startMillis })
    }

    @Test
    fun anEstimateWithoutAnyOfTheFourClassesHasNoSpanButStillEndsTheOneBefore() {
        val spans = estimateSpans(
            listOf(at(0, ActivityType.STILL to 90), at(1, ActivityType.TILTING to 90), at(2), at(3, ActivityType.STILL to 0)),
            maxAge,
        )

        assertEquals(listOf(millis(0) to millis(1)), spans.map { it.startMillis to it.endMillis })
    }

    @Test
    fun theEstimateAtATimeIsTheOneWhoseSpanCoversIt() {
        val estimates = listOf(at(0, ActivityType.STILL to 90), at(1, ActivityType.IN_VEHICLE to 90), at(10, ActivityType.STILL to 90))
        val spans = estimateSpans(estimates, maxAge)

        assertEquals(estimates[1], spans.estimateAt(millis(1)))
        assertEquals(estimates[1], spans.estimateAt(millis(3) - 1))
    }

    @Test
    fun betweenSpansAndOutsideThemThereIsNoEstimate() {
        val spans = estimateSpans(listOf(at(0, ActivityType.STILL to 90), at(10, ActivityType.STILL to 90)), maxAge)

        listOf(millis(-1), millis(2), millis(12)).forEach { assertNull(spans.estimateAt(it)) }
    }
}
