package com.bagelorb.dudepark.domain.detection

import java.util.Random
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.pow
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Test

/** The criterion and its dynamic program, on one block: against `scripts/segmentation/seg.py`, brute force and the noise-free cases. */
class SegmentationTest {
    private fun List<SegmentRun>.text() = joinToString(" ") { "${it.first}-${it.end}-${if (it.isMove) "M" else "S"}" }

    @Test
    fun theReferenceBlocksGiveTheReferenceDecisions() {
        val lines = checkNotNull(javaClass.getResourceAsStream("/segmentation/reference.txt")).bufferedReader().readLines()
        assertEquals(300, lines.size)
        lines.forEachIndexed { number, line ->
            val (locs, rho, cost, segments) = line.split('|')
            val rows = locs.split(';').map { row -> row.split(',').map { it.toDouble() } }
            val column = { i: Int -> DoubleArray(rows.size) { rows[it][i] } }

            val fit = fitBlock(column(0), column(1), column(2), column(3), defaultPriors)

            assertEquals("block $number: segments", segments, fit.segments.text())
            assertEquals("block $number: rho", rho.toDouble(), fit.rho, 0.0)
            assertEquals("block $number: cost", cost.toDouble(), fit.cost, 1e-7 * maxOf(1.0, abs(cost.toDouble())))
        }
    }

    // Noise-free, from `rates.py`: the slowest speed (steps of 0.25 m/min) at which a straight line stops being one Stop.
    private fun line(count: Int, accuracy: Double, speed: Double) = fitBlock(
        DoubleArray(count) { speed * it }, DoubleArray(count), DoubleArray(count) { it.toDouble() }, DoubleArray(count) { sigmaOf(accuracy) }, defaultPriors,
    ).segments

    @Test
    fun aNoiseFreeStrollIsOneMoveAndAStillPhoneOneStop() {
        for (accuracy in listOf(5.0, 15.0, 40.0)) {
            for (count in listOf(10, 20)) {
                assertEquals("$count locs ±$accuracy m", "0-$count-M", line(count, accuracy, STROLL).text())
                assertEquals("$count locs ±$accuracy m", "0-$count-S", line(count, accuracy, 0.0).text())
            }
        }
    }

    @Test
    fun aNoiseFreeMoveStartsAtTheReferenceSpeed() {
        val expected = listOf(
            Triple(10, 5.0, 1.75), Triple(20, 5.0, 1.25), Triple(10, 15.0, 4.5),
            Triple(20, 15.0, 3.0), Triple(10, 40.0, 10.75), Triple(20, 40.0, 6.75),
        )
        for ((count, accuracy, first) in expected) {
            val found = (1..1000).map { it / 4.0 }.first { speed -> line(count, accuracy, speed).any { it.isMove } }

            assertEquals("$count locs ±$accuracy m", first, found, 0.0)
        }
    }

    @Test
    fun aMoveCarriesItsVelocity() {
        val move = line(20, 5.0, STROLL).single()

        assertEquals(STROLL, move.eastMetersPerMinute, 0.1)
        assertEquals(0.0, move.northMetersPerMinute, 1e-9)
    }

    @Test
    fun aBlockOfFewerThanThreeLocsHasNoSegment() {
        assertEquals("", line(2, 5.0, 0.0).text())
    }

    private class Rows(val random: Random, val count: Int) {
        val minutes = DoubleArray(count).also { t -> for (i in 1 until count) t[i] = t[i - 1] + listOf(0.5, 1.0, 1.0, 3.0)[random.nextInt(4)] }
        val sigma = DoubleArray(count) { sigmaOf(3 + random.nextDouble() * 50) }
        val speed = listOf(0.0, 2.0, 40.0, 200.0)[random.nextInt(4)]
        val east = DoubleArray(count) { speed * minutes[it] + random.nextGaussian() * sigma[it] }
        val north = DoubleArray(count) { random.nextGaussian() * sigma[it] }
    }

    /** The whitened rows, computed here from the spec's formulas. */
    private class Whitened(rows: Rows, private val rho: DoubleArray) {
        val mean = rows.minutes.average()
        fun white(value: (Int) -> Double, i: Int) =
            if (i == 0) value(0) / rowsSigma[0] else (value(i) / rowsSigma[i] - rho[i] * value(i - 1) / rowsSigma[i - 1]) / sqrt(1 - rho[i] * rho[i])

        private val rowsSigma = rows.sigma
        val r0 = DoubleArray(rows.count) { white({ 1.0 }, it) }
        val r1 = DoubleArray(rows.count) { white({ k -> rows.minutes[k] - mean }, it) }
        val east = DoubleArray(rows.count) { white({ k -> rows.east[k] }, it) }
        val north = DoubleArray(rows.count) { white({ k -> rows.north[k] }, it) }

        /** c of a segment by fitting it: the residuals after the position (and the velocity, shrunk by its prior), plus the priors' terms. */
        fun cost(first: Int, end: Int, move: Boolean): Double {
            val range = first until end
            val q00 = range.sumOf { r0[it] * r0[it] }
            val across = range.sumOf { r0[it] * r1[it] } / q00
            val e = DoubleArray(r0.size) { r1[it] - r0[it] * across }
            val spread = range.sumOf { e[it] * e[it] }
            var total = 2 * ln1p((80.0 * 30).pow(2) * q00) + 2 * ln(2.0)
            for (y in listOf(east, north)) {
                val a = range.sumOf { r0[it] * y[it] } / q00
                val v = if (move) range.sumOf { e[it] * y[it] } / (spread + 1 / (80.0 * 80)) else 0.0
                total += range.sumOf { (y[it] - r0[it] * a - e[it] * v).pow(2) } + v * v / (80.0 * 80)
            }
            return if (move) total + 2 * ln1p(80.0 * 80 * spread) else total
        }
    }

    @Test
    fun thePrefixSumCostsEqualTheCostsFittedByBruteForce() {
        val random = Random(1)
        repeat(100) {
            val rows = Rows(random, 3 + random.nextInt(30))
            val rho = correlations(rows.minutes, RHO_GRID[random.nextInt(RHO_GRID.size)])
            val block = WhitenedBlock(rows.east, rows.north, rows.minutes, rows.sigma, rho, defaultPriors)
            val brute = Whitened(rows, rho)
            val first = random.nextInt(rows.count - 2)
            val end = first + 3 + random.nextInt(rows.count - first - 2)

            val stop = block.stop(first, end)

            assertEquals(brute.cost(first, end, move = false), stop, 1e-5 * maxOf(1.0, abs(stop)))
            val move = block.move(first, end, stop)
            assertEquals(brute.cost(first, end, move = true), move, 1e-5 * maxOf(1.0, abs(move)))
        }
    }

    @Test
    fun theDynamicProgramFindsTheCheapestOfAllSegmentationsOfSmallBlocks() {
        val random = Random(2)
        repeat(100) { run ->
            val rows = Rows(random, 3 + random.nextInt(6))
            var best = Double.POSITIVE_INFINITY
            var text = ""
            for (r in RHO_GRID) {
                val rho = correlations(rows.minutes, r)
                val brute = Whitened(rows, rho)
                val determinant = 2 * (1 until rows.count).sumOf { ln(1 - rho[it] * rho[it]) }

                fun search(first: Int, cost: Double, segments: List<String>) {
                    if (first == rows.count && cost + determinant < best) {
                        best = cost + determinant
                        text = segments.joinToString(" ")
                    }
                    for (end in first + 3..rows.count) {
                        for (move in listOf(false, true)) search(end, cost + brute.cost(first, end, move), segments + "$first-$end-${if (move) "M" else "S"}")
                    }
                }
                search(0, 0.0, emptyList())
            }

            val fit = fitBlock(rows.east, rows.north, rows.minutes, rows.sigma, defaultPriors)

            assertEquals("run $run", text, fit.segments.text())
            assertEquals("run $run", best, fit.cost, 1e-5 * maxOf(1.0, abs(best)))
        }
    }

    private class Flat(val stop: (Int, Int) -> Double, val move: (Int, Int) -> Double) : SegmentCosts {
        override fun stop(first: Int, end: Int) = stop.invoke(first, end)
        override fun move(first: Int, end: Int, stopCost: Double) = move.invoke(first, end)
    }

    @Test(expected = IllegalStateException::class)
    fun costsThatAreNotNumbersFailWithAClearError() {
        optimalPartition(5, Flat({ _, _ -> Double.NaN }, { _, _ -> Double.NaN }))
    }

    @Test
    fun onATieStopBeatsMove() {
        val found = optimalPartition(5, Flat({ _, _ -> 1.0 }, { _, _ -> 1.0 })).segments

        assertEquals("0-5-S", found.text())
    }

    @Test
    fun onATieTheEarlierStartBeatsTheLaterOne() {
        // Every segment is free, so every partition costs 0: the last segment starts as early as it can.
        assertEquals("0-7-S", optimalPartition(7, Flat({ _, _ -> 0.0 }, { _, _ -> 0.0 })).segments.text())
    }

    @Test
    fun stopBeatsMoveBeforeTheStartDecides() {
        // A Move from 0 and a Stop from 3 cost the same: the Stop wins although it starts later.
        val costs = Flat(
            { first, end -> if ((first == 3 && end == 6) || (first == 0 && end == 3)) 1.0 else 10.0 },
            { first, end -> if (first == 0 && end == 6) 2.0 else 10.0 },
        )

        assertEquals("0-3-S 3-6-S", optimalPartition(6, costs).segments.text())
    }
}
