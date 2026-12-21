package com.bagelorb.dudepark.feature.tracking

import com.bagelorb.dudepark.core.activity.ActivityUpdates
import com.bagelorb.dudepark.core.backup.BackupRefresher
import com.bagelorb.dudepark.core.data.LocationFixRepository
import com.bagelorb.dudepark.core.location.LocationSource
import kotlinx.coroutines.CancellationException

/**
 * Records the location log: stores every fix the [source] delivers and runs the [activityUpdates] meanwhile and
 * lets the [backupRefresher] refresh the backup copy. The foreground
 * [TrackingService] only hosts [run]; cancelling it stops the recording.
 */
class LocationRecorder(
    private val source: LocationSource,
    private val repository: LocationFixRepository,
    private val trackingState: TrackingState,
    private val activityUpdates: ActivityUpdates,
    private val backupRefresher: BackupRefresher,
) {
    /**
     * Suspends until cancelled or the source fails, saving each fix; [TrackingState] is on meanwhile.
     * A source failure ends the run normally with [TrackingState.failure] set, so the UI can say why.
     */
    suspend fun run() {
        trackingState.set(true)
        activityUpdates.start()
        try {
            source.fixes(INTERVAL_MILLIS).collect {
                repository.save(it)
                backupRefresher.onFixSaved()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            trackingState.fail(TrackingFailure.PermissionRevoked)
        } catch (e: Exception) {
            trackingState.fail(TrackingFailure.LocationUnavailable)
        } finally {
            activityUpdates.stop()
            if (trackingState.failure.value == null) trackingState.set(false)
            backupRefresher.onTrackingStopped()
        }
    }

    companion object {
        const val INTERVAL_MILLIS = 60_000L
    }
}
