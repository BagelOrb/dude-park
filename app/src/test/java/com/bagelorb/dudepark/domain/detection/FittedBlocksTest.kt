package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testDetection
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** What [segmentTrack] fits again when it is given the [FittedBlocks] of the runs before it. A fit is seen by its cancellation checks. */
@Category(TestKind.Logic::class)
class FittedBlocksTest {
    /** A block of 30 locs, a gap, and a block of 20. */
    private val log = SimulatedLog().stay(20).walk(10).unrecorded(60).stay(20)
    private val blocks = FittedBlocks()

    /** The checks of a run over the log as it is now, whose segments must be those of a run that keeps nothing. */
    private fun checksOfARun(settings: DetectionSettings = testDetection): Int {
        val checks = AtomicInteger()
        val segments = segmentTrack(log.locs.toList(), settings, blocks) { checks.incrementAndGet() }
        assertEquals(segmentTrack(log.locs.toList(), settings), segments)
        return checks.get()
    }

    private fun checksWithoutKeeping(settings: DetectionSettings = testDetection): Int {
        val checks = AtomicInteger()
        segmentTrack(log.locs.toList(), settings) { checks.incrementAndGet() }
        return checks.get()
    }

    @Test
    fun theSameBlocksAreNotFittedAgain() {
        assertEquals(checksWithoutKeeping(), checksOfARun())

        assertEquals(0, checksOfARun())
    }

    @Test
    fun aNewLocFitsOnlyItsOwnBlockAgain() {
        checksOfARun()

        log.stay(1)

        assertTrue(checksOfARun() in 1..<checksWithoutKeeping() / 2)
    }

    @Test
    fun aChangedLocFitsItsBlockAgain() {
        checksOfARun()

        log.locs[5] = log.locs[5].copy(latitude = log.locs[5].latitude + 0.01)

        assertTrue(checksOfARun() > checksWithoutKeeping() / 2)
    }

    @Test
    fun anotherSettingOfTheFitFitsEveryBlockAgain() {
        checksOfARun()

        listOf(
            testDetection.copy(walkingSpeedMetersPerMinute = testDetection.walkingSpeedMetersPerMinute + 1),
            testDetection.copy(positionReachMinutes = testDetection.positionReachMinutes + 1),
            testDetection.copy(minStopLocs = testDetection.minStopLocs + 1),
        ).forEach { assertEquals(checksWithoutKeeping(it), checksOfARun(it)) }
    }

    @Test
    fun aCancelledRunKeepsTheBlocksItFinished() {
        val all = checksWithoutKeeping()
        val checks = AtomicInteger()
        assertThrows(CancellationException::class.java) {
            segmentTrack(log.locs.toList(), testDetection, blocks) { if (checks.incrementAndGet() == all) throw CancellationException() }
        }

        assertTrue(checksOfARun() in 1..<all / 2)
    }

    @Test
    fun aBlockThatIsNoLongerInTheTrackIsForgotten() {
        checksOfARun()
        segmentTrack(log.locs.drop(30), testDetection, blocks)

        assertTrue(checksOfARun() > checksWithoutKeeping() / 2)
    }
}
