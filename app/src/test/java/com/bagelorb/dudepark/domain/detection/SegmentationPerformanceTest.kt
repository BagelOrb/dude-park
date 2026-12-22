package com.bagelorb.dudepark.domain.detection

import org.junit.Assert.assertTrue
import org.junit.Test

/** docs/specs/track-segmentation.md: a day in one block (1 440 locs) segments in under 1 s on the JVM test machine. */
class SegmentationPerformanceTest {
    @Test
    fun aDayOfLocsSegmentsInUnderASecond() {
        val (block, _) = wholeDay(1, NORMAL, 0.82)
        repeat(2) { wholeDay(2, STROLL, 0.0).first.fit() } // warm-up: the measurement is of compiled code

        val millis = (0 until 3).minOf {
            val start = System.nanoTime()
            block.fit()
            (System.nanoTime() - start) / 1_000_000
        }

        println("RATE | 1440 locs segment in $millis ms")
        assertTrue("$millis ms", millis < 1000)
    }
}
