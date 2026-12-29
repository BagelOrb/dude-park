package com.bagelorb.dudepark.domain.classification

import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class PeriodsTest {
    /** A dot every minute: unit `2i` at minute i, unit `2i + 1` the minute after it. */
    private val units = Units(
        (0..20).map { TrackPoint.Single(Loc(52.0, 5.0, null, null, null, null, Instant.EPOCH.plusSeconds(60L * it), "gps", extra = null)) },
        testClassification,
    )

    /** Runs over the units from and to the minutes given, linked in order, with a class and the score it has for each class. */
    private fun chain(vararg runs: Triple<IntRange, Int, DoubleArray>): List<Run> {
        val made = runs.map { (minutes, classIndex, scores) -> Run(2 * minutes.first, 2 * minutes.last - 1, classIndex, scores) }
        made.zipWithNext().forEach { (a, b) ->
            a.next = b
            b.previous = a
        }
        return made
    }

    private fun scores(still: Double = 0.0, foot: Double = 0.0, bicycle: Double = 0.0, vehicle: Double = 0.0) =
        doubleArrayOf(still, foot, bicycle, vehicle)

    private fun absorbed(runs: List<Run>, minutes: Long = 2): List<Triple<Int, Int, Int>> {
        absorbShortRuns(runs, units, Duration.ofMinutes(minutes).toMillis()) {}
        return generateSequence(runs.first()) { it.next }.map { Triple(it.first, it.last, it.classIndex) }.toList()
    }

    @Test
    fun aShortRunGetsTheClassOfTheNeighbourThatExplainsItsEvidenceBest() {
        val runs = chain(
            Triple(0..5, 1, scores()),
            Triple(5..6, 3, scores(foot = -5.0, bicycle = -1.0, vehicle = 0.0)),
            Triple(6..12, 2, scores()),
        )

        assertEquals(listOf(Triple(0, 9, 1), Triple(10, 23, 2)), absorbed(runs))
    }

    @Test
    fun withoutAPreferenceTheClassFirstInTheOrderWins() {
        val runs = chain(Triple(0..5, 2, scores()), Triple(5..6, 3, scores()), Triple(6..12, 1, scores()))

        assertEquals(listOf(Triple(0, 9, 2), Triple(10, 23, 1)), absorbed(runs))
    }

    @Test
    fun theShortestIsAbsorbedFirst() {
        // Minute 5 to 6 goes to the bicycle of minute 6 to 8, which is then long enough to stay. Had the longer one gone first,
        // it would have walked, and all of it with it.
        val runs = chain(
            Triple(0..5, 1, scores()),
            Triple(5..6, 3, scores(foot = -1.0)),
            Triple(6..8, 2, scores(bicycle = -1.0)),
            Triple(8..12, 1, scores()),
        )

        assertEquals(listOf(Triple(0, 9, 1), Triple(10, 15, 2), Triple(16, 23, 1)), absorbed(runs, minutes = 3))
    }

    @Test
    fun aRunWithoutNeighboursStaysHoweverShort() {
        assertEquals(listOf(Triple(2, 3, 3)), absorbed(chain(Triple(1..2, 3, scores()))))
    }
}
