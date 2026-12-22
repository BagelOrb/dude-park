package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.domain.detection.DetectedSpan
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class CursorReadoutTest {
    private val estimate = ActivityEstimate(Instant.ofEpochMilli(1_000), mapOf(ActivityType.WALKING to 80))
    private val bars = estimateBars(listOf(estimate), Duration.ofMinutes(2))
    private val spans = listOf(DetectedSpan(0, 10_000, ActivityClass.ON_FOOT))
    private val labels = listOf(Label(1, 0, 5_000, LabelClass.ON_FOOT, "shop", 0, 0))
    private val speeds = listOf(SpeedPoint(1_000, 1f), SpeedPoint(9_000, 2f))

    @Test
    fun itNamesWhatIsAtTheCursor() {
        val readout = cursorReadout(2_000, bars, spans, labels, speeds, maxGapMillis = 5_000)

        assertEquals(CursorReadout(2_000, estimate, ActivityClass.ON_FOOT, labels[0], 1f), readout)
    }

    @Test
    fun whereThereIsNothingThereIsNothing() {
        val readout = cursorReadout(200_000, bars, spans, labels, speeds, maxGapMillis = 5_000)

        assertEquals(CursorReadout(200_000, null, null, null, null), readout)
    }

    @Test
    fun theSpeedIsThatOfTheNearestLoc() {
        assertEquals(2f, cursorReadout(8_000, bars, spans, labels, speeds, maxGapMillis = 5_000).metersPerSecond)
    }
}
