package com.bagelorb.dudepark.core.model

import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testDetection
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class ActivityEstimateMatchingTest {
    private fun estimate(time: String) = ActivityEstimate(Instant.parse(time), mapOf(ActivityType.STILL to 90))
    private val locTime = Instant.parse("2026-01-01T12:10:00Z")
    private val maxAge = testDetection.estimateMaxAge

    @Test
    fun theLatestEstimateAtOrBeforeTheLocIsChosen() {
        val older = estimate("2026-01-01T12:08:30Z")
        val newer = estimate("2026-01-01T12:09:30Z")

        assertEquals(newer, estimateFor(locTime, listOf(newer, older, estimate("2026-01-01T12:10:30Z")), maxAge))
    }

    @Test
    fun anEstimateExactlyAtTheLocTimeCounts() {
        val exact = estimate("2026-01-01T12:10:00Z")

        assertEquals(exact, estimateFor(locTime, listOf(exact), maxAge))
    }

    @Test
    fun anEstimateExactlyTwoMinutesEarlierCounts() {
        val edge = estimate("2026-01-01T12:08:00Z")

        assertEquals(edge, estimateFor(locTime, listOf(edge), maxAge))
    }

    @Test
    fun anEstimateMoreThanTwoMinutesEarlierIsTooOld() {
        assertNull(estimateFor(locTime, listOf(estimate("2026-01-01T12:07:59Z")), maxAge))
    }

    @Test
    fun anEstimateAfterTheLocDoesNotBelongToIt() {
        assertNull(estimateFor(locTime, listOf(estimate("2026-01-01T12:10:01Z")), maxAge))
    }

    @Test
    fun noEstimatesMeansNone() {
        assertNull(estimateFor(locTime, emptyList(), maxAge))
    }

    @Test
    fun aLongerMaxAgeLetsAnOlderEstimateBelong() {
        val old = estimate("2026-01-01T12:05:00Z")

        assertNull(estimateFor(locTime, listOf(old), maxAge))
        assertEquals(old, estimateFor(locTime, listOf(old), Duration.ofMinutes(5)))
    }
}
