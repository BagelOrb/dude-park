package com.bagelorb.dudepark.core.model

import com.bagelorb.dudepark.core.testing.testDetection
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ActivityEstimateMatchingTest {
    private fun estimate(time: String) = ActivityEstimate(Instant.parse(time), mapOf(ActivityType.STILL to 90))
    private val fixTime = Instant.parse("2026-01-01T12:10:00Z")
    private val maxAge = testDetection.estimateMaxAge

    @Test
    fun theLatestEstimateAtOrBeforeTheFixIsChosen() {
        val older = estimate("2026-01-01T12:08:30Z")
        val newer = estimate("2026-01-01T12:09:30Z")

        assertEquals(newer, estimateFor(fixTime, listOf(newer, older, estimate("2026-01-01T12:10:30Z")), maxAge))
    }

    @Test
    fun anEstimateExactlyAtTheFixTimeCounts() {
        val exact = estimate("2026-01-01T12:10:00Z")

        assertEquals(exact, estimateFor(fixTime, listOf(exact), maxAge))
    }

    @Test
    fun anEstimateExactlyTwoMinutesEarlierCounts() {
        val edge = estimate("2026-01-01T12:08:00Z")

        assertEquals(edge, estimateFor(fixTime, listOf(edge), maxAge))
    }

    @Test
    fun anEstimateMoreThanTwoMinutesEarlierIsTooOld() {
        assertNull(estimateFor(fixTime, listOf(estimate("2026-01-01T12:07:59Z")), maxAge))
    }

    @Test
    fun anEstimateAfterTheFixDoesNotBelongToIt() {
        assertNull(estimateFor(fixTime, listOf(estimate("2026-01-01T12:10:01Z")), maxAge))
    }

    @Test
    fun noEstimatesMeansNone() {
        assertNull(estimateFor(fixTime, emptyList(), maxAge))
    }

    @Test
    fun aLongerMaxAgeLetsAnOlderEstimateBelong() {
        val old = estimate("2026-01-01T12:05:00Z")

        assertNull(estimateFor(fixTime, listOf(old), maxAge))
        assertEquals(old, estimateFor(fixTime, listOf(old), Duration.ofMinutes(5)))
    }
}
