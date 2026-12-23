package com.bagelorb.dudepark.domain.detection

import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** Marks the tests that take tens of seconds. They run with the others, in CI too; the category is for skipping them by hand. */
interface SlowTest

/** The required full-day simulation of docs/specs/track-segmentation.md (`scripts/segmentation/day.py`): 10 days per case. */
@Category(SlowTest::class)
class SegmentationDayTest {
    @Test
    fun aWholeDayInOneBlockKeepsItsLongStopsAndItsWalks() {
        val failures = mutableListOf<String>()
        for (speed in listOf(STROLL, NORMAL)) {
            for (r in listOf(0.0, 0.82)) failures += shortfalls(speed, r)
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    /** Prints the rates of the days at [speed] with activity recognition correlation [r]; returns those below their threshold. */
    private fun shortfalls(speed: Double, r: Double): List<String> {
        val results = mutableMapOf<String, MutableList<Boolean>>()
        (0 until 10).toList().parallelStream()
            .map { seed -> score(seed, speed, r) }
            .toList()
            .forEach { day -> day.forEach { (key, found) -> results.getOrPut(key) { mutableListOf() } += found } }
        fun rate(key: String) = 100.0 * results.getValue(key).count { it } / results.getValue(key).size
        val rates = results.keys.sorted().joinToString { "$it ${"%.1f".format(rate(it))} % (${results.getValue(it).size})" }
        println("RATE | day, $speed m/min, AR $r | $rates")
        val failures = mutableListOf<String>()
        if (rate(LONG) < 95) failures += "$speed m/min, AR $r: long stops ${rate(LONG)} %"
        if (speed == NORMAL && rate(WALK) < 99) failures += "$speed m/min, AR $r: walks ${rate(WALK)} %"
        if (speed == NORMAL && rate(NO_LOC) < 96) failures += "$speed m/min, AR $r: walk locs ${rate(NO_LOC)} %"
        return failures
    }

    private fun score(seed: Int, speed: Double, r: Double): List<Pair<String, Boolean>> {
        val (block, truth) = wholeDay(seed, speed, r)
        val segments = block.fit()
        return truth.flatMap { part ->
            val stopsMostlyInside = segments.filter { !it.isMove && min(it.end, part.end) - max(it.first, part.first) > (it.end - it.first) / 2.0 }
            when {
                part.kind == "long" ->
                    listOf(LONG to (stopsMostlyInside.size == 1 && stopsMostlyInside[0].shared(part.first, part.end) >= 0.95 * (part.end - part.first)))
                part.kind == "walk" -> listOf(
                    WALK to stopsMostlyInside.isEmpty(),
                    // The last loc of a walk is where the next stay is, so it does not count.
                    NO_LOC to segments.none { !it.isMove && it.shared(part.first, part.end - 1) > 0 },
                )
                else -> listOf(part.kind to foundPause(segments, part.first, part.end))
            }
        }
    }

    private companion object {
        const val LONG = "long stop: one Stop"
        const val WALK = "walk: no Stop inside"
        const val NO_LOC = "walk: no loc in a Stop"
    }
}
