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

    /** A copy of [age] ago, as the state remembers it. */
    private fun knownCopy(age: Duration, kind: BackupKind = BackupKind.FULL) = BackupCopy("content://$kind", clock.instant() - age, 1_000, kind)

    @Test
    fun withoutAnyFullCopyTheFirstSavedLocTriggersOne() = runTest {
        state.copies = listOf(knownCopy(Duration.ofMinutes(1), BackupKind.SMALL))

        refresher.onLocSaved()

        assertEquals(listOf(BackupKind.FULL), backup.kinds)
    }

    @Test
    fun aRestartOfTheAppMakesNoFullCopyWithinADayOfTheLast() = runTest {
        state.copies = listOf(knownCopy(Duration.ofHours(23)))

        refresher.onLocSaved()

        assertEquals(0, backup.count)
    }

    @Test
    fun aLocADayAfterTheLastFullCopyTriggersAnother() = runTest {
        state.copies = listOf(knownCopy(Duration.ofHours(24)))

        refresher.onLocSaved()

        assertEquals(1, backup.count)
    }

    @Test
    fun aCopyFromTheFutureDoesNotHoldBackAnother() = runTest {
        state.copies = listOf(knownCopy(Duration.ofDays(-400)))

        refresher.onLocSaved()

        assertEquals("the clock was set back", 1, backup.count)
    }

    @Test
    fun changesMakeASmallCopyWhichDoesNotCountAsTheDailyOne() = runTest {
        assertTrue(refresher.backUpChanges())
        refresher.onLocSaved()

        assertEquals(listOf(BackupKind.SMALL, BackupKind.FULL), backup.kinds)
    }

    @Test
    fun aSmallCopyThatFailsIsReported() = runTest {
        backup.failure = IOException("disk full")

        assertEquals(false, refresher.backUpChanges())
    }

    @Test
    fun whenNothingWasWrittenTheTimeOfTheLastBackupStays() = runTest {
        backup.isNews = false

        assertTrue(refresher.backUpChanges())

        assertEquals(null, state.lastBackupAt)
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
    fun aFailedBackupIsRetriedAfterHalfAnHourAndNotWithEveryLoc() = runTest {
        backup.failure = IOException("disk full")
        refresher.onLocSaved()
        clock.advance(Duration.ofMinutes(29))
        refresher.onLocSaved()
        assertEquals(1, backup.count)

        clock.advance(Duration.ofMinutes(1))
        refresher.onLocSaved()

        assertEquals(2, backup.count)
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
        state.copies = listOf(knownCopy(Duration.ofHours(5)))
        refresher.onLocSaved()
        assertEquals(0, backup.count)
        settings.set("tracking.fullBackupHours", 5)

        refresher.onLocSaved()

        assertEquals(1, backup.count)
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
        clock.advance(Duration.ofHours(24))
        refresher.onLocSaved()

        assertEquals(2, backup.count)
        assertEquals(Instant.parse("2026-01-01T10:00:00Z"), state.lastBackupAt)
    }

    @Test
    fun backupsNeverRunAtTheSameTime() = runTest {
        var running = 0
        var most = 0
        val slow = object : DatabaseBackup {
            override suspend fun backUp(kind: BackupKind): Boolean {
                running++
                most = maxOf(most, running)
                delay(1_000)
                running--
                return true
            }
        }
        val refresher = BackupRefresher(slow, clock, settings, state) { _, error -> errors += error }

        launch { refresher.backUpNow() }
        launch { refresher.backUpChanges() }
        launch { refresher.onTrackingStopped() }
        advanceUntilIdle()

        assertEquals(1, most)
    }
}
