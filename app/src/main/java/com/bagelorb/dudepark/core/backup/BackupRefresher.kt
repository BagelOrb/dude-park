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

/** Makes the backup copy: snapshots the database and writes the snapshot outside the app. Throws if that fails. */
interface DatabaseBackup {
    suspend fun backUp()
}

/**
 * Decides when the backup copy is refreshed: when tracking stops, and while tracking at most every interval,
 * checked after a loc is saved; the interval is the `tracking.backupIntervalMinutes` setting, read each time. A successful backup is
 * recorded in [state]. A failing backup is passed to [log] and never thrown, so it can't stop tracking. A failed attempt counts for the
 * interval too, so a broken backup isn't retried with every loc.
 */
class BackupRefresher(
    private val backup: DatabaseBackup,
    private val clock: Clock,
    private val settings: SettingsRepository,
    /** Where the time of each successful backup is recorded; null where no backup copy is made. */
    private val state: BackupState?,
    private val log: (message: String, error: Throwable) -> Unit,
) {
    private var lastAttempt: Instant? = null

    /** One backup at a time: they share the snapshot file. */
    private val running = Mutex()

    suspend fun onLocSaved() {
        val last = lastAttempt
        val interval = Duration.ofMinutes(settings.settings.value[SettingKeys.BACKUP_INTERVAL_MINUTES].toLong())
        if (last == null || !clock.instant().isBefore(last + interval)) attempt()
    }

    /** After a restore, or an edit of the parking marks or park pins ([EditBackup]): not held back by the interval, but it starts one. */
    suspend fun backUpNow() = attempt()

    /** Runs to the end even while the recording is being cancelled. */
    suspend fun onTrackingStopped() = withContext(NonCancellable) { attempt() }

    @Suppress("TooGenericExceptionCaught") // a failing backup must never stop the recording; logged
    private suspend fun attempt() = running.withLock {
        lastAttempt = clock.instant()
        try {
            backup.backUp()
            state?.lastBackupAt = clock.instant()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Backup copy failed", e)
        }
    }
}
