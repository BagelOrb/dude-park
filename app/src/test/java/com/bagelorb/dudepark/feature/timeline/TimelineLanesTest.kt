package com.bagelorb.dudepark.feature.timeline

import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineLanesTest {
    private val layout = timelineLayout(widthPx = 400f, gutterPx = 48f, detectionPx = 24f, speedPx = 56f, gapPx = 8f)

    @Test
    fun theLanesFollowTheGutterInOrderAndEndAtTheRightEdge() {
        assertEquals(48f, layout.activity.startPx, 0.001f)
        assertEquals(layout.activity.endPx + 8f, layout.detection.startPx, 0.001f)
        assertEquals(layout.detection.endPx + 8f, layout.labels.startPx, 0.001f)
        assertEquals(layout.labels.endPx + 8f, layout.speed.startPx, 0.001f)
        assertEquals(400f, layout.speed.endPx, 0.001f)
    }

    @Test
    fun detectionAndSpeedAreFixedAndActivityAndLabelsShareTheRest() {
        assertEquals(24f, layout.detection.widthPx, 0.001f)
        assertEquals(56f, layout.speed.widthPx, 0.001f)
        val rest = 400f - 48f - 24f - 56f - 3 * 8f
        assertEquals(rest * 0.55f, layout.activity.widthPx, 0.001f)
        assertEquals(rest * 0.45f, layout.labels.widthPx, 0.001f)
    }

    @Test
    fun aScreenTooNarrowGivesNoNegativeWidths() {
        val narrow = timelineLayout(widthPx = 100f, gutterPx = 48f, detectionPx = 24f, speedPx = 56f, gapPx = 8f)

        assertEquals(0f, narrow.activity.widthPx, 0.001f)
        assertEquals(0f, narrow.labels.widthPx, 0.001f)
    }
}
