package com.bagelorb.dudepark.feature.tracking

import android.database.SQLException
import com.bagelorb.dudepark.core.activity.ActivityUpdates
import com.bagelorb.dudepark.core.backup.BackupRefresher
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.location.LocationSource
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.pins.ParkPinKeeper
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsRepository
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/**
 * Records the location log: stores every loc the [source] delivers, runs the [activityUpdates] meanwhile, and lets [parkPins] keep
 * the pins and the [backupRefresher] refresh the backup copy. The foreground
 * [TrackingService] only hosts [run]; cancelling it stops the recording. The loc and activity intervals are the
 * `tracking.*` settings, read when [run] starts.
 */
class LocationRecorder(
    private val source: LocationSource,
    private val repository: LocRepository,
    private val trackingState: TrackingState,
    private val activityUpdates: ActivityUpdates,
    private val parkPins: ParkPinKeeper,
    private val backupRefresher: BackupRefresher,
    private val settings: SettingsRepository,
    private val log: (message: String, error: Throwable) -> Unit,
) {
    /** Held while locs can be saved: a run that starts right after a cancelled one waits until that has saved its last. */
    private val recording = Mutex()

    /** Keeps [endUpdatesUnlessRecording] from ending the updates of a recording that is just starting. */
    private val updatesLock = Any()

    /**
     * Suspends until cancelled or the source fails, saving each loc; [TrackingState] is on meanwhile.
     * A failure of the source or the database ends the run normally with [TrackingState.failure] set, so the UI can say why.
     * A cancelled run ends only after saving what the source still had.
     */
    suspend fun run() {
        recording.lock()
        try {
            record()
        } finally {
            recording.unlock()
            parkPins.onTrackingStopped() // before the backup, so that it holds the last pin
            backupRefresher.onTrackingStopped()
        }
    }

    @Suppress("TooGenericExceptionCaught") // recording boundary: any failure ends the run with a reason on screen; logged
    private suspend fun record() {
        val current = settings.settings.value
        val activityInterval = current[SettingKeys.ACTIVITY_INTERVAL_SECONDS] * 1000L
        var estimating = synchronized(updatesLock) {
            trackingState.set(true)
            activityUpdates.start(activityInterval)
        }
        var lastSaved = Instant.MIN
        var isSaving = false // stays true if a save fails, whatever it throws
        // Not cancellable: a cancelled save doesn't say whether the loc was stored.
        suspend fun save(loc: Loc) = withContext(NonCancellable) {
            isSaving = true
            repository.save(loc)
            isSaving = false
            lastSaved = loc.time
            trackingState.onLocSaved()
        }
        try {
            source.locs(
                current[SettingKeys.LOC_INTERVAL_SECONDS] * 1000L,
                onCancelled = { late -> late.filter { it.time > lastSaved }.forEach { save(it) } },
            ).collect {
                save(it)
                currentCoroutineContext().ensureActive() // stopped during the save: start nothing any more
                // Android doesn't tell when the permission is granted. Without estimates GPS never rests, so locs keep coming to ask at.
                if (!estimating) estimating = activityUpdates.start(activityInterval)
                parkPins.lookSoon()
                backupRefresher.onLocSaved()
            }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            fail(e, TrackingFailure.StorageFailed) // nobody stopped it: a closed database cancels its queries
        } catch (e: SQLException) {
            fail(e, TrackingFailure.StorageFailed)
        } catch (e: SecurityException) {
            fail(e, TrackingFailure.PermissionRevoked)
        } catch (e: Exception) {
            fail(e, if (isSaving) TrackingFailure.StorageFailed else TrackingFailure.LocationUnavailable)
        } finally {
            activityUpdates.stop()
            if (trackingState.lastFailure == null) trackingState.set(false)
        }
    }

    private fun fail(error: Exception, reason: TrackingFailure) {
        log("Recording stopped: $reason", error)
        trackingState.fail(reason)
    }

    /**
     * Ends the activity updates if nothing is recorded, and returns whether that was so. Call it when an estimate comes in: the
     * registration outlives a process that dies while tracking, and then nothing else ends it.
     */
    fun endUpdatesUnlessRecording(): Boolean = synchronized(updatesLock) {
        val isLeftover = !trackingState.isTracking.value
        if (isLeftover) activityUpdates.stop()
        isLeftover
    }
}
