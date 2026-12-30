package com.bagelorb.dudepark.feature.map.maplibre

import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class ResizeFramesTest {
    private val frames = ResizeFrames()

    /** Lets the map draw for as long as it is asked to; how many frames that were. */
    private fun drawn(): Int = generateSequence { frames.onFrame() }.take(100).takeWhile { it }.count() + 1

    @Test
    fun aResizedMapDrawsMoreThanTheSixFramesMapLibreWaitsForAndThenStops() {
        assertTrue(frames.onSize(1080, 1800))

        val drawn = drawn()

        assertTrue("$drawn", drawn in 7..30)
        assertFalse(frames.onFrame())
    }

    @Test
    fun aLayoutAtTheSameSizeAsksForNothing() {
        frames.onSize(1080, 1800)
        drawn()

        assertFalse(frames.onSize(1080, 1800))
        assertFalse(frames.onFrame())
    }

    @Test
    fun aResizeWhileDrawingStartsTheCountAgain() {
        frames.onSize(1080, 2400)
        val afterOne = drawn()
        frames.onSize(1080, 1800)
        repeat(3) { frames.onFrame() }

        assertTrue(frames.onSize(1080, 1700))

        assertTrue(drawn() == afterOne)
    }

    @Test
    fun aViewWithoutASizeAsksForNothing() {
        assertFalse(frames.onSize(1080, 0))
    }
}
