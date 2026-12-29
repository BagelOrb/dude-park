package com.bagelorb.dudepark.domain.classification

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.LocExtra
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** The units of a track, their distance windows and the weight of each piece of evidence, at points worked out by hand. */
@Category(TestKind.Logic::class)
class EvidenceTest {
    private fun at(seconds: Int): Instant = Instant.EPOCH.plusSeconds(seconds.toLong())

    private fun dot(seconds: Int, north: Double = 0.0, speed: Float? = null) = TrackPoint.Single(
        Loc(north / METERS_PER_DEGREE, 5.0, 15.1f, null, speed, null, at(seconds), "gps", extra = null),
    )

    private fun stop(from: Int, to: Int) = TrackPoint.Stationary(0.0, 5.0, at(from), at(to), locCount = 5, accuracyMeters = 5f)

    private fun evidence(points: List<TrackPoint>, estimates: List<ActivityEstimate> = emptyList(), settings: ClassificationSettings = testClassification) =
        Evidence(Units(points, settings), estimates, settings)

    private fun times(factor: Double, logs: DoubleArray) = DoubleArray(logs.size) { factor * logs[it] }

    @Test
    fun unitsFollowEachOtherAndALocWithinAStopSitsAtItsEnd() {
        val units = Units(listOf(stop(0, 600), dot(300), dot(660), dot(1000)), testClassification)

        assertEquals(listOf(0L, 600L, 600L, 600L, 660L, 660L, 1000L), units.start.map { it / 1000 })
        assertEquals(listOf(600L, 600L, 600L, 660L, 660L, 1000L, 1000L), units.end.map { it / 1000 })
        // The last piece is longer than the gap.
        assertEquals(listOf(true, true, true, true, true, false, true), (0..6).map(units::isTracked))
    }

    @Test
    fun theWindowOfAPieceReachesHalfTheWindowFromItsMiddle() {
        val units = Units((0..30).map { dot(it * 10) }, testClassification)

        val windows = DistanceWindows(units, testClassification)

        // The middle of the piece from 100 s to 110 s is 105 s; two minutes around it are 45 s to 165 s.
        assertEquals(5 to 16, windows.first[10] to windows.last[10])
        assertEquals(0 to 6, windows.first[0] to windows.last[0])
    }

    @Test
    fun aWindowNeverGoesPastAStopOrAnUntrackedPiece() {
        val points = listOf(dot(0), dot(10), stop(20, 30), dot(40), dot(50), dot(1000), dot(1010))
        val wide = testClassification.copy(distanceWindow = Duration.ofMinutes(30))

        val windows = DistanceWindows(Units(points, wide), wide)

        assertEquals(listOf(0 to 2, 0 to 2, 2 to 4, 2 to 4), (0..3).map { windows.first[it] to windows.last[it] })
        assertEquals(5 to 6, windows.first[5] to windows.last[5])
    }

    @Test
    fun aWindowOfNothingIsThePieceItself() {
        val none = testClassification.copy(distanceWindow = Duration.ZERO)

        val windows = DistanceWindows(Units((0..5).map { dot(it * 10) }, none), none)

        assertEquals(2 to 3, windows.first[2] to windows.last[2])
    }

    @Test
    fun theSpeedOfADotCountsForHalfOfEachPieceBesideIt() {
        val evidence = evidence(listOf(dot(0), dot(20, speed = 3f), dot(60)))
        // Halves of 20 s and 40 s are 30 s, half of the evidence time of a minute; without an accuracy the speed has the default one.
        val expected = times(0.5, logSpeedLikelihoods(3.0, testClassification.defaultSpeedAccuracyMetersPerSecond, testClassification))

        assertArrayEquals(expected, evidence.speed(2), 1e-12)
    }

    private fun withSpeedAccuracy(accuracy: Float?) = dot(0, speed = 3f).let {
        TrackPoint.Single(it.loc.copy(extra = LocExtra.of(accuracy)))
    }

    private fun speedOf(accuracy: Float?) = requireNotNull(evidence(listOf(withSpeedAccuracy(accuracy))).speedLikelihoods(0))

    @Test
    fun theSpeedAccuracyOfALocSaysHowFarToTrustItsSpeed() {
        assertArrayEquals(logSpeedLikelihoods(3.0, 2.0, testClassification), speedOf(2f), 1e-12)
        // 3 m/s fits a walk or a bicycle far better than standing: a vague speed tells them apart less.
        fun spread(logs: DoubleArray) = logs.max() - logs.min()
        assertTrue(spread(speedOf(5f)) < spread(speedOf(0.5f)))
    }

    @Test
    fun aLocWithoutAUsableSpeedAccuracyHasTheDefaultOne() {
        val default = logSpeedLikelihoods(3.0, testClassification.defaultSpeedAccuracyMetersPerSecond, testClassification)

        assertArrayEquals(default, speedOf(null), 1e-12)
        assertArrayEquals(default, speedOf(0f), 1e-12)
    }

    @Test
    fun theSpeedOfADotAloneCountsFully() {
        val expected = logSpeedLikelihoods(3.0, testClassification.defaultSpeedAccuracyMetersPerSecond, testClassification)

        assertArrayEquals(expected, evidence(listOf(dot(0, speed = 3f))).speed(0), 1e-12)
    }

    @Test
    fun aPieceIsTheDistanceOverItsWindowOnceHoweverLong() {
        // 300 m in the 180 s of the piece; an accuracy of 15.1 m is a σ of 10 m at each end.
        val evidence = evidence(listOf(dot(0), dot(180, north = 300.0)))
        val expected = times(1.0, logSpeedLikelihoods(300.0 / 180, Math.hypot(10.0, 10.0) / 180, testClassification))

        assertArrayEquals(expected, evidence.way(1), 1e-5)
    }

    @Test
    fun windowsThatOverlapCountTheirDistanceOnce() {
        // A dot every 20 s: the window of the piece in the middle holds 5 pieces, 100 s, so it counts for a fifth of those.
        val evidence = evidence((0..10).map { dot(20 * it, north = 100.0 * it) })
        val expected = times(20.0 / 100, logSpeedLikelihoods(5.0, Math.hypot(10.0, 10.0) / 100, testClassification))

        assertArrayEquals(expected, evidence.way(11), 1e-5)
    }

    @Test
    fun aStopStandsStillForItsDuration() {
        val expected = times(10.0, logSpeedLikelihoods(0.0, 0.0, testClassification))

        assertArrayEquals(expected, evidence(listOf(stop(0, 600))).way(0), 1e-9)
    }

    @Test
    fun anEstimateHoldsUntilTheNextOneAndNoLongerThanItsAge() {
        val vehicle = ActivityEstimate(at(0), mapOf(ActivityType.IN_VEHICLE to 100))
        val walking = ActivityEstimate(at(90), mapOf(ActivityType.WALKING to 100))
        val evidence = evidence(listOf(dot(60), dot(300)), listOf(vehicle, walking))
        // In the piece from 60 s to 300 s: the first holds for 30 s, the second from 90 s to 210 s. Each counts 1.5 per minute.
        val first = times(1.5 * 0.5, logEstimateLikelihoods(vehicle, 0.05)!!)
        val second = times(1.5 * 2.0, logEstimateLikelihoods(walking, 0.05)!!)

        assertArrayEquals(DoubleArray(4) { first[it] + second[it] }, evidence.estimate(1), 1e-12)
        assertNull("a dot beside a tracked piece has no estimate of its own", evidence.estimate(0))
    }

    @Test
    fun extremeSettingsAndDegenerateLocsGiveFiniteShares() {
        val extreme = testClassification.copy(
            onFoot = testClassification.onFoot.copy(standstillFraction = 0.0),
            outlierFraction = 0.001,
            speedWeight = 0.0,
            distanceWindow = Duration.ZERO,
            typicalPeriod = Duration.ofMinutes(1),
        )
        val points = listOf(dot(0, speed = 500f), dot(0, north = 9000.0), stop(5, 5), dot(5, speed = 0f))
        val estimates = listOf(ActivityEstimate(at(0), mapOf(ActivityType.STILL to 100)))

        val result = classifyActivity(points, estimates, extreme)

        points.indices.map(result::evidenceOf).flatMap { listOfNotNull(it.speed, it.way, it.estimate) }.forEach { scores ->
            assertEquals(1.0, scores.shares().values.sum(), 1e-9)
        }
    }

    private companion object {
        const val METERS_PER_DEGREE = 111_195.08
    }
}
