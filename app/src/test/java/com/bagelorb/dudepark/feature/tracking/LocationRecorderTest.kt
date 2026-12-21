package com.bagelorb.dudepark.feature.tracking

import com.bagelorb.dudepark.core.backup.BackupRefresher
import com.bagelorb.dudepark.core.location.LocationSource
import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.core.testing.FakeActivityUpdates
import com.bagelorb.dudepark.core.testing.FakeDatabaseBackup
import com.bagelorb.dudepark.core.testing.FakeLocationFixRepository
import com.bagelorb.dudepark.core.testing.FakeLocationSource
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.aFix
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LocationRecorderTest {
    private val source = FakeLocationSource()
    private val repository = FakeLocationFixRepository()
    private val trackingState = TrackingState()
    private val activityUpdates = FakeActivityUpdates()
    private val backup = FakeDatabaseBackup()
    private val backupErrors = mutableListOf<Throwable>()
    private val settings = testSettingsRepository()
    private val refresher = BackupRefresher(backup, TestClock(), settings, null) { _, error -> backupErrors += error }
    private val recorder = LocationRecorder(source, repository, trackingState, activityUpdates, refresher, settings)

    @Test
    fun everyEmittedFixIsSavedInOrder() = runTest {
        val job = launch { recorder.run() }
        runCurrent()
        val first = aFix(latitude = 1.0, time = Instant.parse("2026-01-01T10:00:00Z"))
        val second = aFix(latitude = 2.0, time = Instant.parse("2026-01-01T10:01:00Z"))
        source.emitFix(first)
        source.emitFix(second)
        runCurrent()

        assertEquals(listOf(first, second), repository.saved)
        job.cancel()
    }

    @Test
    fun fixesAreRequestedEverySixtySeconds() = runTest {
        val job = launch { recorder.run() }
        runCurrent()

        assertEquals(listOf(60_000L), source.requestedIntervals)
        job.cancel()
    }

    @Test
    fun fixesAreRequestedAtTheConfiguredInterval() = runTest {
        settings.set("tracking.fixIntervalSeconds", 120)
        val job = launch { recorder.run() }
        runCurrent()

        assertEquals(listOf(120_000L), source.requestedIntervals)
        job.cancel()
    }

    @Test
    fun activityEstimatesAreRequestedAtTheConfiguredInterval() = runTest {
        settings.set("tracking.activityIntervalSeconds", 90)
        val job = launch { recorder.run() }
        runCurrent()

        assertEquals(listOf(90_000L), activityUpdates.startIntervals)
        job.cancel()
    }

    @Test
    fun anIntervalChangedWhileTrackingTakesEffectWhenTrackingStartsAgain() = runTest {
        val job = launch { recorder.run() }
        runCurrent()
        settings.set("tracking.fixIntervalSeconds", 30)
        job.cancel()
        runCurrent()
        val again = launch { recorder.run() }
        runCurrent()

        assertEquals(listOf(60_000L, 30_000L), source.requestedIntervals)
        again.cancel()
    }

    @Test
    fun cancellingStopsListeningAndSavingFixes() = runTest {
        val job = launch { recorder.run() }
        runCurrent()
        assertEquals(1, source.activeFixCollectors)
        job.cancel()
        runCurrent()
        source.emitFix(aFix())
        runCurrent()

        assertEquals(0, source.activeFixCollectors)
        assertTrue(repository.saved.isEmpty())
    }

    @Test
    fun trackingIsOnOnlyWhileTheRecorderRuns() = runTest {
        assertFalse(trackingState.isTracking.value)
        val job = launch { recorder.run() }
        runCurrent()
        assertTrue(trackingState.isTracking.value)
        job.cancel()
        runCurrent()

        assertFalse(trackingState.isTracking.value)
    }

    private fun failingWith(error: Exception) = object : LocationSource by source {
        override fun fixes(intervalMillis: Long) = flow<LocationFix> { throw error }
    }

    @Test
    fun aSourceFailureEndsTheRunWithTrackingOffAndNoException() = runTest {
        LocationRecorder(failingWith(IllegalStateException("no Play Services")), repository, trackingState, activityUpdates, refresher, settings).run()

        assertFalse(trackingState.isTracking.value)
    }

    @Test
    fun revokedPermissionIsReportedAsTheReasonTrackingStopped() = runTest {
        LocationRecorder(failingWith(SecurityException("revoked")), repository, trackingState, activityUpdates, refresher, settings).run()

        assertEquals(TrackingFailure.PermissionRevoked, trackingState.failure.value)
    }

    @Test
    fun anyOtherSourceFailureIsReportedAsLocationUnavailable() = runTest {
        LocationRecorder(failingWith(IllegalStateException("no Play Services")), repository, trackingState, activityUpdates, refresher, settings).run()

        assertEquals(TrackingFailure.LocationUnavailable, trackingState.failure.value)
    }

    @Test
    fun startingAgainClearsThePreviousFailure() = runTest {
        LocationRecorder(failingWith(SecurityException("revoked")), repository, trackingState, activityUpdates, refresher, settings).run()
        val job = launch { recorder.run() }
        runCurrent()

        assertNull(trackingState.failure.value)
        job.cancel()
    }

    @Test
    fun stoppingNormallyLeavesNoFailure() = runTest {
        val job = launch { recorder.run() }
        runCurrent()
        job.cancel()
        runCurrent()

        assertNull(trackingState.failure.value)
    }

    @Test
    fun aFailureReportedByTheServiceIsKeptAndTrackingStaysOff() {
        trackingState.fail(TrackingFailure.PermissionRevoked)

        assertEquals(TrackingFailure.PermissionRevoked, trackingState.failure.value)
        assertFalse(trackingState.isTracking.value)
    }

    @Test
    fun activityUpdatesRunExactlyWhileTheRecorderRuns() = runTest {
        assertFalse(activityUpdates.running)
        val job = launch { recorder.run() }
        runCurrent()
        assertTrue(activityUpdates.running)

        job.cancel()
        runCurrent()
        assertFalse(activityUpdates.running)
        assertEquals(1, activityUpdates.startCount)
    }

    @Test
    fun activityUpdatesStopWhenTheSourceFails() = runTest {
        LocationRecorder(failingWith(IllegalStateException("provider failed")), repository, trackingState, activityUpdates, refresher, settings).run()

        assertFalse(activityUpdates.running)
        assertEquals(1, activityUpdates.stopCount)
    }

    @Test
    fun theFirstSavedFixTriggersABackupCopy() = runTest {
        val job = launch { recorder.run() }
        runCurrent()
        source.emitFix(aFix())
        runCurrent()

        assertEquals(1, backup.count)
        job.cancel()
    }

    @Test
    fun stoppingTrackingRefreshesTheBackupCopy() = runTest {
        val job = launch { recorder.run() }
        runCurrent()
        job.cancel()
        runCurrent()

        assertEquals(1, backup.count)
    }

    @Test
    fun aFailingBackupDoesNotStopTracking() = runTest {
        backup.failure = IllegalStateException("no space")
        val job = launch { recorder.run() }
        runCurrent()
        source.emitFix(aFix(latitude = 1.0))
        source.emitFix(aFix(latitude = 2.0))
        runCurrent()

        assertEquals(listOf(1.0, 2.0), repository.saved.map { it.latitude })
        assertTrue(trackingState.isTracking.value)
        job.cancel()
    }
}
