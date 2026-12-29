package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testDetection
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

/** [withoutJumps], with a jump speed of 30 km/h: 500 m in a minute. */
@Category(TestKind.Logic::class)
class JumpsTest {
    private val t0 = Instant.parse("2026-01-01T10:00:00Z")

    /** A loc [metersNorth] of the origin; one degree of latitude is about 111 195 m. */
    private fun at(minutes: Double, metersNorth: Double, speed: Float? = null, accuracy: Float? = 20f): Loc = aLoc(
        latitude = 52.0 + metersNorth / 111_195,
        accuracyMeters = accuracy,
        time = t0.plusMillis((minutes * 60_000).toLong()),
    ).copy(speedMetersPerSecond = speed)

    private fun ignored(vararg locs: Loc): List<Int> {
        val kept = withoutJumps(locs.toList(), testDetection)
        return locs.indices.filter { locs[it] !in kept }
    }

    @Test
    fun oneLocFarAwayBetweenTwoAtOneSpotIsIgnored() =
        assertEquals(listOf(1), ignored(at(0.0, 0.0), at(1.0, 5000.0), at(2.0, 10.0), at(3.0, 0.0)))

    @Test
    fun soIsOneDuringAWalk() = assertEquals(listOf(1), ignored(at(0.0, 0.0), at(1.0, 2000.0), at(2.0, 160.0)))

    @Test
    fun aRideThatGoesOnStays() = assertEquals(emptyList<Int>(), ignored(at(0.0, 0.0), at(1.0, 1000.0), at(2.0, 2000.0)))

    @Test
    fun ofARideOutAndBackOnlyTheTurnIsIgnored() =
        assertEquals(listOf(2), ignored(at(0.0, 0.0), at(1.0, 700.0), at(2.0, 1400.0), at(3.0, 700.0), at(4.0, 0.0)))

    @Test
    fun aJumpThatABicycleCouldMakeStays() = assertEquals(emptyList<Int>(), ignored(at(0.0, 0.0), at(1.0, 400.0), at(2.0, 0.0)))

    @Test
    fun aLocThatReportsMovementStays() = assertEquals(emptyList<Int>(), ignored(at(0.0, 0.0), at(1.0, 700.0, speed = 12f), at(2.0, 0.0)))

    @Test
    fun withALongGapThereIsTimeForARealTrip() = assertEquals(emptyList<Int>(), ignored(at(0.0, 0.0), at(3.0, 5000.0), at(6.0, 0.0)))

    @Test
    fun aLocWithoutAccuracyMayStillBeAJump() = assertEquals(listOf(1), ignored(at(0.0, 0.0), at(1.0, 5000.0, accuracy = null), at(2.0, 0.0)))

    @Test
    fun aGoodLocBetweenTwoCoarseOnesStays() =
        assertEquals(emptyList<Int>(), ignored(at(0.0, 1000.0, accuracy = 1500f), at(1.0, 0.0, accuracy = 10f), at(2.0, 1100.0, accuracy = 1500f)))

    @Test
    fun theTrackSkipsAJump() {
        val home = (0..9).map { at(it.toDouble(), 0.0) }
        val locs = home + at(9.5, 3000.0) + (10..19).map { at(it.toDouble(), 0.0) }

        val stop = detectTrack(locs, emptyList(), testDetection).single() as TrackPoint.Stationary

        assertEquals(20, stop.locCount)
        assertEquals(20, undetectedTrack(locs, testDetection).size)
    }
}
