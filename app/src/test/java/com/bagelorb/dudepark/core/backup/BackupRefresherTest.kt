package com.bagelorb.dudepark.core.backup

import com.bagelorb.dudepark.core.testing.FakeBackupState
import com.bagelorb.dudepark.core.testing.FakeDatabaseBackup
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import java.io.IOException
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.Logic::class)
class BackupRefresherTest {
    private val backup = FakeDatabaseBackup()
    private val clock = TestClock()
    private val errors = mutableListOf<Throwable>()
    private val settings = testSettingsRepository()
    private val state = FakeBackupState()
    private val refresher = BackupRefresher(backup, clock, settings, state) { _, error -> errors += error }

    @Test
    fun theFirstSavedLocTriggersABackup() = runTest {
        refresher.onLocSaved()

        assertEquals(1, backup.count)
    }

    @Test
    fun locsWithinThirtyMinutesOfTheLastBackupDoNotTriggerAnother() = runTest {
        refresher.onLocSaved()
        clock.advance(Duration.ofMinutes(29))
        refresher.onLocSaved()

        assertEquals(1, backup.count)
    }

    @Test
    fun aLocThirtyMinutesAfterTheLastBackupTriggersAnother() = runTest {
        refresher.onLocSaved()
        clock.advance(Duration.ofMinutes(30))
        refresher.onLocSaved()

        assertEquals(2, backup.count)
    }

    @Test
    fun stoppingTrackingAlwaysBacksUp() = runTest {
        refresher.onLocSaved()
        refresher.onTrackingStopped()

        assertEquals(2, backup.count)
    }

    @Test
    fun aBackupFailureIsLoggedAndNotThrown() = runTest {
        val error = IOException("disk full")
        backup.failure = error
        refresher.onLocSaved()
        refresher.onTrackingStopped()

        assertEquals(listOf<Throwable>(error, error), errors)
    }

    @Test
    fun aFailedBackupIsNotRetriedWithEveryLoc() = runTest {
        backup.failure = IOException("disk full")
        refresher.onLocSaved()
        clock.advance(Duration.ofMinutes(1))
        refresher.onLocSaved()

        assertEquals(1, backup.count)
    }

    @Test
    fun cancellationIsNotSwallowed() = runTest {
        backup.failure = CancellationException("cancelled")
        var thrown = false
        try {
            refresher.onLocSaved()
        } catch (expected: CancellationException) {
            thrown = true
        }

        assertTrue(thrown)
        assertTrue(errors.isEmpty())
    }

    @Test
    fun theIntervalComesFromTheSettingsAndIsReadLive() = runTest {
        refresher.onLocSaved()
        settings.set("tracking.backupIntervalMinutes", 5)
        clock.advance(Duration.ofMinutes(5))

        refresher.onLocSaved()

        assertEquals(2, backup.count)
    }

    @Test
    fun aSuccessfulBackupRecordsItsTime() = runTest {
        refresher.onLocSaved()

        assertEquals(Instant.parse("2026-01-01T10:00:00Z"), state.lastBackupAt)
    }

    @Test
    fun aFailedBackupDoesNotChangeTheRecordedTime() = runTest {
        refresher.onLocSaved()
        backup.failure = IOException("disk full")
        clock.advance(Duration.ofMinutes(30))
        refresher.onLocSaved()

        assertEquals(Instant.parse("2026-01-01T10:00:00Z"), state.lastBackupAt)
    }

    @Test
    fun backupsNeverRunAtTheSameTime() = runTest {
        var running = 0
        var most = 0
        val slow = object : DatabaseBackup {
            override suspend fun backUp() {
                running++
                most = maxOf(most, running)
                delay(1_000)
                running--
            }
        }
        val refresher = BackupRefresher(slow, clock, settings, state) { _, error -> errors += error }

        launch { refresher.backUpNow() }
        launch { refresher.onTrackingStopped() }
        advanceUntilIdle()

        assertEquals(1, most)
    }
}
