package com.bagelorb.dudepark.feature.tracking

import com.bagelorb.dudepark.core.backup.BackupRefresher
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeActivityUpdates
import com.bagelorb.dudepark.core.testing.FakeDatabaseBackup
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeLocationSource
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testParkPinKeeper
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** *Stop* while GPS rests: the [LocationRecorder] and the [StillSkippingSource] together leave a whole log. */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.Logic::class)
class StopWhileStillTest {
    private val start = Instant.parse("2026-01-01T10:00:00Z")
    private val gps = FakeLocationSource()
    private val estimates = FakeActivityEstimateRepository()
    private val clock = TestClock(start)
    private val settings = testSettingsRepository()
    private val log = FakeLocRepository()
    private val trackingState = TrackingState()
    private val activityUpdates = FakeActivityUpdates()

    /** As the database: a loc can be stored although whoever saved it was cancelled before hearing so. */
    private val slowLog = object : LocRepository by log {
        override suspend fun save(loc: Loc) {
            log.save(loc)
            delay(SAVE_MILLIS)
        }
    }
    private val recorder = LocationRecorder(
        StillSkippingSource(gps, estimates, settings, clock), slowLog, trackingState, activityUpdates,
        testParkPinKeeper(log, settings = settings), BackupRefresher(FakeDatabaseBackup(), clock, settings, null) { _, _ -> }, settings,
    ) { _, _ -> }

    private suspend fun TestScope.estimate(minute: Int) {
        estimates.save(ActivityEstimate(start + Duration.ofMinutes(minute.toLong()), mapOf(ActivityType.STILL to 100)))
        runCurrent()
    }

    /** Records minutes 0 to 3, still, after which GPS rests; then the phone sleeps until minute 20, without a timer or an estimate. */
    private suspend fun TestScope.sleepWhileStill() {
        runCurrent()
        (0..3).forEach {
            estimate(it)
            if (gps.activeLocCollectors == 1) gps.emitLoc(aLoc(time = start + Duration.ofMinutes(it.toLong())))
            advanceTimeBy(2 * SAVE_MILLIS)
        }
        assertEquals("GPS rests", 0, gps.activeLocCollectors)
        clock.advance(Duration.ofMinutes(20))
    }

    private fun minutesSaved() = log.saved.map { Duration.between(start, it.time).toMinutes().toInt() }

    @Test
    fun stoppingAfterALongSleepLogsTheStillPeriodUpToOneIntervalBeforeTheStop() = runTest {
        val job = launch { recorder.run() }
        sleepWhileStill()

        job.cancel()
        job.join()

        assertEquals((0..19).toList(), minutesSaved())
        assertEquals(setOf(Loc.REPEATED), log.saved.drop(4).map { it.provider }.toSet())
    }

    @Test
    fun stoppingWhileTheLogCatchesUpNeitherLosesNorDoublesALoc() = runTest {
        val job = launch { recorder.run() }
        sleepWhileStill()
        estimate(20)
        advanceTimeBy(5 * SAVE_MILLIS + SAVE_MILLIS / 2)
        assertTrue("halfway", log.saved.size in 5..19)

        job.cancel()
        job.join()

        assertEquals((0..20).toList(), minutesSaved())
    }

    @Test
    fun startingRightAfterStopWaitsForTheLastLocsOfTheStoppedRecording() = runTest {
        val stopped = launch { recorder.run() }
        sleepWhileStill()

        stopped.cancel()
        val next = launch { recorder.run() }
        runCurrent()
        assertEquals("GPS waits", 0, gps.activeLocCollectors)
        advanceTimeBy(30 * SAVE_MILLIS)
        runCurrent()
        gps.emitLoc(aLoc(time = start + Duration.ofMinutes(20)))
        runCurrent()

        assertEquals((0..20).toList(), minutesSaved())
        assertTrue(trackingState.isTracking.value)
        assertTrue(activityUpdates.running)
        next.cancel()
    }

    @Test
    fun aStartThatIsStoppedWhileItWaitsRecordsNothing() = runTest {
        val stopped = launch { recorder.run() }
        sleepWhileStill()

        stopped.cancel()
        val next = launch { recorder.run() }
        runCurrent()
        next.cancel()
        stopped.join()
        next.join()

        assertEquals(1, gps.requestedIntervals.size)
        assertFalse(trackingState.isTracking.value)
    }

    @Test
    fun whatIsSavedAfterStopDoesNotStartTheActivityUpdates() = runTest {
        activityUpdates.permitted = false
        val job = launch { recorder.run() }
        sleepWhileStill()
        estimate(20)
        advanceTimeBy(5 * SAVE_MILLIS + SAVE_MILLIS / 2)

        activityUpdates.permitted = true
        job.cancel()
        job.join()

        assertEquals((0..20).toList(), minutesSaved())
        assertEquals(0, activityUpdates.startCount)
    }

    private companion object {
        const val SAVE_MILLIS = 10L
    }
}
