package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.testing.TestKind
import java.util.concurrent.ForkJoinPool
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** docs/specs/track-segmentation.md: a day in one block (1 440 locs) segments in under 1 s on the JVM test machine. */
@Category(TestKind.Simulation::class)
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

        // The values of ρ are fitted on the common pool, so the time depends on its size.
        val pool = "${Runtime.getRuntime().availableProcessors()} processors, parallelism ${ForkJoinPool.commonPool().parallelism}"
        println("RATE | 1440 locs segment in $millis ms ($pool)")
        assertTrue("$millis ms ($pool)", millis < 1000)
    }
}
