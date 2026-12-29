package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class CursorReadoutTest {
    private val estimate = ActivityEstimate(Instant.ofEpochMilli(1_000), mapOf(ActivityType.WALKING to 80))
    private val estimates = estimateSpans(listOf(estimate), Duration.ofMinutes(2))
    private val periods = listOf(ActivityPeriod(0, 10_000, ActivityClass.ON_FOOT))
    private val speeds = listOf(SpeedPoint(1_000, 1f), SpeedPoint(9_000, 2f))

    @Test
    fun itNamesWhatIsAtTheCursor() {
        val readout = cursorReadout(2_000, estimates, periods, speeds, maxGapMillis = 5_000, nowMillis = 1_000_000)

        assertEquals(CursorReadout(2_000, estimate, ActivityClass.ON_FOOT, 1f), readout)
    }

    @Test
    fun whereThereIsNothingThereIsNothing() {
        val readout = cursorReadout(200_000, estimates, periods, speeds, maxGapMillis = 5_000, nowMillis = 1_000_000)

        assertEquals(CursorReadout(200_000, null, null, null), readout)
    }

    @Test
    fun theSpeedIsThatOfTheNearestLoc() {
        assertEquals(2f, cursorReadout(8_000, estimates, periods, speeds, maxGapMillis = 5_000, nowMillis = 1_000_000).metersPerSecond)
    }

    @Test
    fun afterNowThereIsNothingHoweverRecentTheLastDataIs() {
        val readout = cursorReadout(9_500, estimates, periods, speeds, maxGapMillis = 5_000, nowMillis = 9_400)

        assertEquals(CursorReadout(9_500, null, null, null), readout)
    }
}
