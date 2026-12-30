package com.bagelorb.dudepark.core.backup

import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsRepository
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Makes a backup copy: snapshots the database and writes the snapshot outside the app. Throws if that fails. */
interface DatabaseBackup {
    /** Whether a copy was written: none is of what the last small one holds already. */
    suspend fun backUp(kind: BackupKind): Boolean
}

/**
 * Decides when a full backup copy is made: when tracking stops, after a restore of locs, and while tracking once a day
 * (`tracking.fullBackupHours`), checked after a loc is saved. It counts from the last copy that [state] knows, so a restart of the app
 * makes none. The small ones are [ChangeBackup]'s. The time of each copy is recorded in [state]. A failure is passed to [log] and never
 * thrown, so it can't stop tracking; a full copy that failed is tried again after `tracking.backupRetryMinutes`, not with every loc.
 */
class BackupRefresher(
    private val backup: DatabaseBackup,
    private val clock: Clock,
    private val settings: SettingsRepository,
    /** What is known of the copies made; null where no backup copy is made. */
    private val state: BackupState?,
    private val log: (message: String, error: Throwable) -> Unit,
) {
    /** The last time a full copy was tried since the app started. */
    private var lastAttempt: Instant? = null

    /** One backup at a time: they share the snapshot file. */
    private val running = Mutex()

    suspend fun onLocSaved() {
        val current = settings.settings.value
        val lastCopy = state?.copies(BackupKind.FULL)?.firstOrNull()?.madeAt
        val isRecent = isWithin(Duration.ofHours(current[SettingKeys.FULL_BACKUP_HOURS].toLong()), lastCopy) ||
            isWithin(Duration.ofMinutes(current[SettingKeys.BACKUP_RETRY_MINUTES].toLong()), lastAttempt)
        if (!isRecent) backUpFully()
    }

    /** Whether [time] is less than [span] ago. One in the future is not: the clock was set back, and could be far behind it. */
    private fun isWithin(span: Duration, time: Instant?): Boolean {
        val now = clock.instant()
        return time != null && time <= now && now < time + span
    }

    /** After a restore: not held back by the interval. */
    suspend fun backUpNow() {
        backUpFully()
    }

    /** Runs to the end even while the recording is being cancelled. */
    suspend fun onTrackingStopped() = withContext(NonCancellable) { backUpNow() }

    /** After a change of anything but the log. Returns false if that failed. */
    suspend fun backUpChanges(): Boolean = attempt(BackupKind.SMALL)

    private suspend fun backUpFully() {
        lastAttempt = clock.instant()
        attempt(BackupKind.FULL)
    }

    @Suppress("TooGenericExceptionCaught") // a failing backup must never stop the recording; logged
    private suspend fun attempt(kind: BackupKind): Boolean = running.withLock {
        try {
            if (backup.backUp(kind)) state?.lastBackupAt = clock.instant()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Backup copy failed", e)
            false
        }
    }
}
