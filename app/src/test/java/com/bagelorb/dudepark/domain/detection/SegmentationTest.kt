package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.testing.TestKind
import java.util.Random
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.pow
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

/** The criterion, the posterior and the dynamic programs, on one block: against `scripts/segmentation/seg.py`, brute force and the noise-free cases. */
@Category(TestKind.Logic::class)
class SegmentationTest {
    private fun List<SegmentRun>.text() = joinToString(" ") { "${it.first}-${it.end}-${if (it.isMove) "M" else "S"}" }

    @Test
    fun theReferenceBlocksGiveTheReferenceDecisions() {
        val lines = checkNotNull(javaClass.getResourceAsStream("/segmentation/posterior-reference.txt")).bufferedReader().readLines()
        assertEquals(300, lines.size)
        lines.forEachIndexed { number, line ->
            val columns = line.split('|')
            val (locs, rho, z) = columns
            val rows = locs.split(';').map { row -> row.split(',').map { it.toDouble() } }
            val column = { i: Int -> DoubleArray(rows.size) { rows[it][i] } }

            val fit = fitBlock(column(0), column(1), column(2), column(3), defaultPriors)

            assertEquals("block $number: segments", columns[4], fit.segments.text())
            assertEquals("block $number: rho", rho.toDouble(), fit.rho, 0.0)
            assertEquals("block $number: z", z.toDouble(), fit.z, 1e-7 * maxOf(1.0, abs(z.toDouble())))
            val expected = columns[3].split(',').map { it.toDouble() }.toDoubleArray()
            assertArrayEquals("block $number: P(Stop)", expected, fit.stopProbability, 1e-7)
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
            Triple(20, 15.0, 3.0), Triple(10, 40.0, 10.75), Triple(20, 40.0, 7.0),
        )
        for ((count, accuracy, first) in expected) {
            val found = (1..1000).map { it / 4.0 }.first { speed -> line(count, accuracy, speed).any { it.isMove } }

            assertEquals("$count locs ±$accuracy m", first, found, 0.0)
        }
    }

    @Test
    fun aStillBlockShorterThanAStopIsOneMoveAndOfFiveLocsOneStop() {
        assertEquals("0-3-M", line(3, 15.0, 0.0).text())
        assertEquals("0-4-M", line(4, 15.0, 0.0).text())
        assertEquals("0-5-S", line(5, 15.0, 0.0).text())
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

    /** Every segmentation of [count] locs into Stops of at least [minStop] and Moves of at least 3 locs. */
    private fun segmentations(count: Int, minStop: Int, first: Int = 0): List<List<SegmentRun>> {
        if (first == count) return listOf(emptyList())
        return (first + 1..count).flatMap { end ->
            listOf(false, true).filter { move -> end - first >= if (move) 3 else minStop }
                .flatMap { move -> segmentations(count, minStop, end).map { listOf(SegmentRun(first, end, move)) + it } }
        }
    }

    private fun WhitenedBlock.cost(run: SegmentRun) = stop(run.first, run.end).let { if (run.isMove) move(run.first, run.end, it) else it }

    @Test
    fun theForwardSumsAndTheStopProbabilitiesEqualThoseOfAllSegmentationsOfSmallBlocks() {
        val random = Random(2)
        repeat(100) { run ->
            val rows = Rows(random, 3 + random.nextInt(7))
            val minStop = 3 + random.nextInt(3)
            val rho = correlations(rows.minutes, RHO_GRID[random.nextInt(RHO_GRID.size)])
            val block = WhitenedBlock(rows.east, rows.north, rows.minutes, rows.sigma, rho, defaultPriors)
            val all = segmentations(rows.count, minStop).map { segments -> segments to exp(-segments.sumOf { block.cost(it) } / 2) }
            val total = all.sumOf { it.second }
            val probability = DoubleArray(rows.count) { loc ->
                all.filter { (segments, _) -> segments.any { !it.isMove && loc >= it.first && loc < it.end } }.sumOf { it.second } / total
            }

            val forward = forwardSums(rows.count, block, minStop)

            assertEquals("run $run: ln F(m)", ln(total), forward[rows.count], 1e-9 * maxOf(1.0, abs(ln(total))))
            assertArrayEquals("run $run", probability, stopProbabilities(rows.count, block, minStop, forward), 1e-9)
        }
    }

    @Test
    fun theSegmentsAreTheCheapestWithinTheLabelledRuns() {
        val random = Random(3)
        repeat(100) { run ->
            val rows = Rows(random, 6 + random.nextInt(4))
            val block = WhitenedBlock(rows.east, rows.north, rows.minutes, rows.sigma, correlations(rows.minutes, 0.3), defaultPriors)
            val split = 3 + random.nextInt(rows.count - 5)
            val stops = BooleanArray(rows.count) { it < split }
            val expected = segmentations(rows.count, 3)
                .filter { segments -> segments.all { s -> (s.first until s.end).all { stops[it] != s.isMove } } }
                .minBy { segments -> segments.sumOf { block.cost(it) } }

            assertEquals("run $run", expected.text(), cheapestWithinRuns(stops, block, 3).text())
        }
    }

    private fun labels(minStop: Int, vararg probabilities: Double) =
        labelStops(probabilities, minStop).joinToString("") { if (it) "S" else "M" }

    @Test
    fun theLabelsAgreeBestWithTheStopProbabilitiesInRunsOfTheMinimumLengths() {
        assertEquals("SSSSSMMM", labels(5, 0.9, 0.9, 0.9, 0.9, 0.9, 0.1, 0.1, 0.1))
        // Three likely Stop locs are too few for a run of 5, and the five around them do not pay for it.
        assertEquals("MMMMMMMM", labels(5, 0.1, 0.1, 0.7, 0.7, 0.7, 0.1, 0.1, 0.1))
        assertEquals("MMMSSSMMM", labels(3, 0.1, 0.1, 0.1, 0.9, 0.9, 0.9, 0.1, 0.1, 0.1))
        // A Move has at least 3 locs: the two unlikely locs at the end join the Stop.
        assertEquals("SSSSSSSS", labels(5, 0.9, 0.9, 0.9, 0.9, 0.9, 0.9, 0.4, 0.4))
    }

    @Test
    fun aStopRunIsTakenOnlyWhenItBeatsTheMoveRun() {
        assertEquals("MMMMM", labels(5, 0.5, 0.5, 0.5, 0.5, 0.5))
    }

    private class Flat(val stop: (Int, Int) -> Double, val move: (Int, Int) -> Double) : SegmentCosts {
        override fun stop(first: Int, end: Int) = stop.invoke(first, end)
        override fun move(first: Int, end: Int, stopCost: Double) = move.invoke(first, end)
    }

    @Test
    fun onATieTheEarlierStartBeatsTheLaterOne() {
        // Every segment is free, so every segmentation costs 0: the last segment starts as early as it can.
        val free = Flat({ _, _ -> 0.0 }, { _, _ -> 0.0 })

        assertEquals("0-7-S", cheapestWithinRuns(BooleanArray(7) { true }, free, 3).text())
        assertEquals("0-7-M", cheapestWithinRuns(BooleanArray(7), free, 3).text())
    }

    @Test(expected = IllegalStateException::class)
    fun costsThatAreNotNumbersFailWithAClearError() {
        forwardSums(5, Flat({ _, _ -> Double.NaN }, { _, _ -> Double.NaN }), 5)
    }

    @Test
    fun aMinimumOfThreeLocsLetsAThreeLocStillBlockBeAStop() {
        val three = SegmentationPriors(walkingSpeedMetersPerMinute = 80.0, positionReachMinutes = 30.0, minStopLocs = 3)

        val fit = fitBlock(DoubleArray(3), DoubleArray(3), DoubleArray(3) { it.toDouble() }, DoubleArray(3) { sigmaOf(15.0) }, three)

        assertEquals("0-3-S", fit.segments.text())
    }

    @Test
    fun aBlockShorterThanAStopIsOneMoveHoweverLongTheMinimum() {
        val ten = SegmentationPriors(walkingSpeedMetersPerMinute = 80.0, positionReachMinutes = 30.0, minStopLocs = 10)
        // Out and back: two Moves would fit far better, but the block is too short to hold a Stop and is one Move.
        val east = DoubleArray(9) { 200.0 * minOf(it, 8 - it) }

        val fit = fitBlock(east, DoubleArray(9), DoubleArray(9) { it.toDouble() }, DoubleArray(9) { sigmaOf(5.0) }, ten)

        assertEquals("0-9-M", fit.segments.text())
        assertArrayEquals(DoubleArray(9), fit.stopProbability, 0.0)
    }
}
