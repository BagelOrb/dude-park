package com.bagelorb.dudepark.feature.tracking

import android.database.sqlite.SQLiteException
import com.bagelorb.dudepark.core.backup.BackupKind
import com.bagelorb.dudepark.core.backup.BackupRefresher
import com.bagelorb.dudepark.core.backup.DatabaseBackup
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.location.LocationSource
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeActivityUpdates
import com.bagelorb.dudepark.core.testing.FakeDatabaseBackup
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeLocationSource
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testParkPinKeeper
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import java.time.Instant
import kotlinx.coroutines.CancellationException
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
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.Logic::class)
class LocationRecorderTest {
    private val source = FakeLocationSource()
    private val repository = FakeLocRepository()
    private val trackingState = TrackingState()
    private val activityUpdates = FakeActivityUpdates()
    private val backup = FakeDatabaseBackup()
    private val backupErrors = mutableListOf<Throwable>()
    private val settings = testSettingsRepository()
    private val logged = mutableListOf<String>()
    private val refresher = BackupRefresher(backup, TestClock(), settings, null) { _, error -> backupErrors += error }
    private val recorder = LocationRecorder(source, repository, trackingState, activityUpdates, testParkPinKeeper(repository, settings = settings), refresher, settings) { message, _ -> logged += message }

    @Test
    fun everyEmittedLocIsSavedInOrder() = runTest {
        val job = launch { recorder.run() }
        runCurrent()
        val first = aLoc(latitude = 1.0, time = Instant.parse("2026-01-01T10:00:00Z"))
        val second = aLoc(latitude = 2.0, time = Instant.parse("2026-01-01T10:01:00Z"))
        source.emitLoc(first)
        source.emitLoc(second)
        runCurrent()

        assertEquals(listOf(first, second), repository.saved)
        job.cancel()
    }

    @Test
    fun locsAreRequestedEverySixtySeconds() = runTest {
        val job = launch { recorder.run() }
        runCurrent()

        assertEquals(listOf(60_000L), source.requestedIntervals)
        job.cancel()
    }

    @Test
    fun locsAreRequestedAtTheConfiguredInterval() = runTest {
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
    fun parkPinsAreKeptWhileTrackingAndWhenItStopsBeforeTheBackup() = runTest {
        val drive = SimulatedLog().stay(20).drive(10)
        val clock = TestClock(drive.now)
        val estimates = FakeActivityEstimateRepository()
        drive.estimates.forEach { estimates.save(it) }
        val pins = FakeParkPinRepository()
        val pinsAtBackup = mutableListOf<Int>()
        val lateBackup = object : DatabaseBackup {
            override suspend fun backUp(kind: BackupKind): Boolean {
                pinsAtBackup += pins.parked.size
                return true
            }
        }
        val refresher = BackupRefresher(lateBackup, clock, settings, null) { _, error -> throw AssertionError(error) }
        val keeper = testParkPinKeeper(repository, estimates, pins, settings, clock)
        val job = launch { LocationRecorder(source, repository, trackingState, activityUpdates, keeper, refresher, settings) { message, _ -> logged += message }.run() }
        runCurrent()
        drive.locs.forEach {
            source.emitLoc(it)
            runCurrent()
        }
        assertEquals(emptyList<ParkPin>(), pins.parked)
        job.cancel()
        runCurrent()

        assertEquals(listOf(Transport.VEHICLE), pins.parked.map { it.transport })
        assertEquals(1, pinsAtBackup.last())
    }

    @Test
    fun cancellingStopsListeningAndSavingLocs() = runTest {
        val job = launch { recorder.run() }
        runCurrent()
        assertEquals(1, source.activeLocCollectors)
        job.cancel()
        runCurrent()
        source.emitLoc(aLoc())
        runCurrent()

        assertEquals(0, source.activeLocCollectors)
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
        override fun locs(intervalMillis: Long, onCancelled: suspend (List<Loc>) -> Unit) = flow<Loc> { throw error }
    }

    @Test
    fun aSourceFailureEndsTheRunWithTrackingOffAndNoException() = runTest {
        LocationRecorder(failingWith(IllegalStateException("no Play Services")), repository, trackingState, activityUpdates, testParkPinKeeper(repository, settings = settings), refresher, settings) { message, _ -> logged += message }.run()

        assertFalse(trackingState.isTracking.value)
    }

    @Test
    fun revokedPermissionIsReportedAsTheReasonTrackingStopped() = runTest {
        LocationRecorder(failingWith(SecurityException("revoked")), repository, trackingState, activityUpdates, testParkPinKeeper(repository, settings = settings), refresher, settings) { message, _ -> logged += message }.run()

        assertEquals(TrackingFailure.PermissionRevoked, trackingState.failure.value)
        assertEquals(listOf("Recording stopped: PermissionRevoked"), logged)
    }

    @Test
    fun anyOtherSourceFailureIsReportedAsLocationUnavailable() = runTest {
        LocationRecorder(failingWith(IllegalStateException("no Play Services")), repository, trackingState, activityUpdates, testParkPinKeeper(repository, settings = settings), refresher, settings) { message, _ -> logged += message }.run()

        assertEquals(TrackingFailure.LocationUnavailable, trackingState.failure.value)
        assertEquals(listOf("Recording stopped: LocationUnavailable"), logged)
    }

    @Test
    fun aDatabaseThatCancelsTheSaveIsAFailureToo() = runTest {
        val closed = object : LocRepository by repository {
            override suspend fun save(loc: Loc) = throw CancellationException("the database was closed")
        }
        val job = launch { LocationRecorder(source, closed, trackingState, activityUpdates, testParkPinKeeper(repository, settings = settings), refresher, settings) { message, _ -> logged += message }.run() }
        runCurrent()
        source.emitLoc(aLoc())
        runCurrent()

        assertTrue(job.isCompleted)
        assertEquals(TrackingFailure.StorageFailed, trackingState.failure.value)
    }

    @Test
    fun aSaveThatFailsIsNotBlamedOnTheLocationProvider() = runTest {
        val full = object : LocRepository by repository {
            override suspend fun save(loc: Loc) = error("disk full")
        }
        val job = launch { LocationRecorder(source, full, trackingState, activityUpdates, testParkPinKeeper(repository, settings = settings), refresher, settings) { message, _ -> logged += message }.run() }
        runCurrent()
        source.emitLoc(aLoc())
        runCurrent()

        assertTrue(job.isCompleted)
        assertEquals(TrackingFailure.StorageFailed, trackingState.failure.value)
    }

    @Test
    fun aDatabaseErrorWhileReadingIsNotBlamedOnTheLocationProviderEither() = runTest {
        LocationRecorder(failingWith(SQLiteException()), repository, trackingState, activityUpdates, testParkPinKeeper(repository, settings = settings), refresher, settings) { message, _ -> logged += message }.run()

        assertEquals(TrackingFailure.StorageFailed, trackingState.failure.value)
    }

    @Test
    fun startingAgainClearsThePreviousFailure() = runTest {
        LocationRecorder(failingWith(SecurityException("revoked")), repository, trackingState, activityUpdates, testParkPinKeeper(repository, settings = settings), refresher, settings) { message, _ -> logged += message }.run()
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
    fun activityUpdatesStartOnceThePermissionIsGrantedWhileTracking() = runTest {
        activityUpdates.permitted = false
        val job = launch { recorder.run() }
        runCurrent()
        source.emitLoc(aLoc())
        runCurrent()
        assertFalse(activityUpdates.running)

        activityUpdates.permitted = true
        repeat(2) {
            source.emitLoc(aLoc())
            runCurrent()
        }

        assertEquals(listOf(60_000L), activityUpdates.startIntervals)
        job.cancel()
    }

    @Test
    fun updatesLeftByAProcessThatDiedAreEnded() {
        activityUpdates.start(60_000)

        assertTrue(recorder.endUpdatesUnlessRecording())

        assertFalse(activityUpdates.running)
    }

    @Test
    fun updatesOfTheRunningRecordingGoOn() = runTest {
        val job = launch { recorder.run() }
        runCurrent()

        assertFalse(recorder.endUpdatesUnlessRecording())

        assertTrue(activityUpdates.running)
        job.cancel()
    }

    @Test
    fun activityUpdatesStopWhenTheSourceFails() = runTest {
        LocationRecorder(failingWith(IllegalStateException("provider failed")), repository, trackingState, activityUpdates, testParkPinKeeper(repository, settings = settings), refresher, settings) { message, _ -> logged += message }.run()

        assertFalse(activityUpdates.running)
        assertEquals(1, activityUpdates.stopCount)
    }

    @Test
    fun theFirstSavedLocTriggersABackupCopy() = runTest {
        val job = launch { recorder.run() }
        runCurrent()
        source.emitLoc(aLoc())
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
        source.emitLoc(aLoc(latitude = 1.0))
        source.emitLoc(aLoc(latitude = 2.0))
        runCurrent()

        assertEquals(listOf(1.0, 2.0), repository.saved.map { it.latitude })
        assertTrue(trackingState.isTracking.value)
        job.cancel()
    }
}
