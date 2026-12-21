package com.bagelorb.dudepark.core.model

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ActivityEstimateTest {
    private val time = Instant.parse("2026-01-01T12:00:00Z")

    @Test
    fun mostLikelyIsTheTypeWithTheHighestConfidence() {
        val estimate = ActivityEstimate(time, mapOf(ActivityType.STILL to 10, ActivityType.IN_VEHICLE to 85, ActivityType.UNKNOWN to 5))

        assertEquals(ActivityType.IN_VEHICLE to 85, estimate.mostLikely())
    }

    @Test
    fun mostLikelyIsNullWhenNothingWasReported() {
        assertNull(ActivityEstimate(time, emptyMap()).mostLikely())
    }
}
