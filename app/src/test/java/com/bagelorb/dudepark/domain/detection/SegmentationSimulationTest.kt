package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/**
 * The required simulation tests of docs/specs/track-segmentation.md: seeded cases, with the thresholds of its table. The measured rates are
 * printed (and are in the test report), 200 seeds per case and 400 for the walks, the short still blocks and the city
 * block.
 */
@Category(TestKind.Simulation::class)
class SegmentationSimulationTest {
    private fun rate(name: String, required: Double, seeds: Int = 200, success: (Int) -> Boolean): String? {
        val rate = 100.0 * (0 until seeds).count(success) / seeds
        println("RATE | $name | ${"%.1f".format(rate)} % | required ${"%.0f".format(required)} %")
        return if (rate < required) "$name: $rate % is below $required %" else null
    }

    private fun assertAll(failures: List<String?>) {
        val missed = failures.filterNotNull()
        assertTrue(missed.joinToString("\n"), missed.isEmpty())
    }

    private fun List<SegmentRun>.kinds() = joinToString("") { if (it.isMove) "M" else "S" }

    @Test
    fun walksThroughStreetsHaveNoStop() = assertAll(
        listOf(
            Walk("5-25 m", 5.0, 25.0, 1.0, stroll = 97.0, normal = 99.0),
            Walk("15-40 m", 15.0, 40.0, 1.0, stroll = 90.0, normal = 99.0),
            Walk("5-25 m, error 1.5x", 5.0, 25.0, 1.5, stroll = 97.0, normal = 99.0),
        ).flatMap { w ->
            listOf(STROLL to w.stroll, NORMAL to w.normal).flatMap { (v, required) ->
                listOf(0.0, 0.82).map { r ->
                    rate("walk, $v m/min, ${w.name}, AR $r", required, 400) { seed ->
                        streetWalk(seed, v, r, w.minAccuracy, w.maxAccuracy, w.errorScale).fit().all { it.isMove }
                    }
                }
            }
        },
    )

    private class Walk(val name: String, val minAccuracy: Double, val maxAccuracy: Double, val errorScale: Double, val stroll: Double, val normal: Double)

    @Test
    fun aStillBlockOfFiveLocsOrMoreIsOneStop() = assertAll(
        listOf(5, 6, 8, 12).flatMap { n ->
            listOf(0.0, 0.82).map { r -> rate("still, $n locs, AR $r", 96.0, 400) { stillPhone(it, n, r).fit().kinds() == "S" } }
        },
    )

    @Test
    fun aStillBlockShorterThanAStopIsOneMove() = assertAll(
        listOf(3, 4).flatMap { n ->
            listOf(0.0, 0.82).map { r -> rate("still, $n locs, AR $r", 99.0, 400) { stillPhone(it, n, r).fit().kinds() == "M" } }
        },
    )

    @Test
    fun aLongStillBlockIsOneStop() = assertAll(
        listOf(60, 200).flatMap { n ->
            listOf(0.0, 0.5, 0.7, 0.82, 0.9).map { r -> rate("still, $n locs, AR $r", 97.0) { stillPhone(it, n, r).fit().kinds() == "S" } }
        },
    )

    @Test
    fun aCityBlockWalkHasNoStop() = assertAll(
        listOf(0.0, 0.82).map { r ->
            rate("city block, AR $r", 96.0, 400) { seed -> cityBlockWalk(seed, r).fit().all { it.isMove } }
        },
    )

    @Test
    fun aStraightWalkHasNoStop() = assertAll(
        listOf(STROLL, NORMAL).map { v -> rate("(a) straight walk, $v m/min", 97.0) { seed -> straightWalk(seed, v).fit().all { it.isMove } } },
    )

    @Test
    fun aStopWalkStopIsFoundWithItsChangePoints() = assertAll(
        listOf(Triple(STROLL, 0.0, 91.0), Triple(STROLL, 0.82, 96.0), Triple(NORMAL, 0.0, 97.0), Triple(NORMAL, 0.82, 96.0)).map { (v, r, required) ->
            rate("(b) $v m/min, AR $r", required) { seed ->
                val found = stopWalkStop(seed, 10, v, r).fit()
                found.kinds() == "SMS" && near(found[1].first, 30) && near(found[1].end, 40)
            }
        },
    )

    @Test
    fun aShortWalkBetweenTwoStopsIsAMove() = assertAll(
        listOf(STROLL, NORMAL).flatMap { v ->
            listOf(0.0, 0.82).map { r ->
                rate("(d) $v m/min, AR $r", 96.0) { seed -> stopWalkStop(seed, 6, v, r).fit().any { it.isMove && it.first < 36 && it.end > 30 } }
            }
        },
    )

    @Test
    fun aPauseInAWalkIsFound() = assertAll(
        listOf(
            Case(5, STROLL, 0.0, 90.0), Case(5, STROLL, 0.82, 80.0), Case(5, NORMAL, 0.0, 96.0), Case(5, NORMAL, 0.82, 92.0),
            Case(10, STROLL, 0.0, 97.0), Case(10, STROLL, 0.82, 97.0), Case(10, NORMAL, 0.0, 97.0), Case(10, NORMAL, 0.82, 97.0),
        ).map { c ->
            rate("${c.locs}-loc pause, ${c.speed} m/min, AR ${c.r}", c.required) { seed ->
                foundPause(pausedWalk(seed, c.locs, c.speed, c.r).fit(), 10, 10 + c.locs)
            }
        },
    )

    private class Case(val locs: Int, val speed: Double, val r: Double, val required: Double)
}
