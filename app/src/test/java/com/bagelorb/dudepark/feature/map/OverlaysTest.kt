package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.testing.TestKind
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class OverlaysTest {
    private val maxGap = Duration.ofMinutes(5)

    @Test
    fun aTickSitsWhereAStopAndAMoveMeet() {
        val before = move(0, 0)
        val after = move(160, 160)
        val track = listOf(loc(0, 51.99, move = before), stop(60, 100, 52.0), loc(160, 52.01, move = after))

        val ticks = segmentTicks(track, maxGap)

        assertEquals(listOf(60_000L, 100_000L), ticks.map { it.timeMillis })
        assertEquals(GeoPoint(52.0, 5.0), ticks[0].position)
        // Each points away from the stop along its piece, so the tick can be moved off the stop's dot.
        assertEquals(180f, ticks[0].bearingDegrees, 0.5f) // back south, where the track came from
        assertEquals(0f, ticks[1].bearingDegrees, 0.5f) // on northwards
    }

    @Test
    fun aLoneLocBetweenAStopAndAMoveDoesNotHideTheirBoundary() {
        val after = move(200, 260)
        val track = listOf(stop(0, 100, 52.0), loc(150, 51.99), loc(200, 52.01, move = after), loc(260, 52.02, move = after))

        val ticks = segmentTicks(track, maxGap)

        assertEquals(listOf(100_000L), ticks.map { it.timeMillis })
        assertEquals(180f, ticks[0].bearingDegrees, 0.5f) // along the piece the map draws from the stop
    }

    @Test
    fun noTickWithoutAMoveOrAcrossARecordingGapOrWithoutAStop() {
        assertEquals(emptyList<SegmentTick>(), segmentTicks(listOf(stop(0, 100), loc(150, 52.01), stop(200, 300, 52.02)), maxGap))
        assertEquals(emptyList<SegmentTick>(), segmentTicks(listOf(stop(0, 100), loc(2000, 52.01, move = move(2000, 2000))), maxGap))
        assertEquals(emptyList<SegmentTick>(), segmentTicks(listOf(loc(0, move = move(0, 60)), loc(60, 52.01, move = move(0, 60))), maxGap))
    }

    @Test
    fun ticksAreHiddenWithTheSegmentsOrTheDetectionLayer() {
        assertTrue(MapLayers().ticks)
        assertFalse(MapLayers(MapLayer.entries.toSet() - MapLayer.SEGMENTS).ticks)
        assertFalse(MapLayers(MapLayer.entries.toSet() - MapLayer.DETECTION).ticks)
    }
}
