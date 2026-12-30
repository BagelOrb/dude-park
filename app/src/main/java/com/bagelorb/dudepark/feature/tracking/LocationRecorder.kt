package com.bagelorb.dudepark.feature.tracking

import com.bagelorb.dudepark.core.activity.ActivityUpdates
import com.bagelorb.dudepark.core.backup.BackupRefresher
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.location.LocationSource
import com.bagelorb.dudepark.core.pins.ParkPinKeeper
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsRepository
import kotlinx.coroutines.CancellationException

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
    /** Keeps [endUpdatesUnlessRecording] from ending the updates of a recording that is just starting. */
    private val updatesLock = Any()

    /**
     * Suspends until cancelled or the source fails, saving each loc; [TrackingState] is on meanwhile.
     * A source failure ends the run normally with [TrackingState.failure] set, so the UI can say why.
     */
    @Suppress("TooGenericExceptionCaught") // recording boundary: any failure ends the run with a reason on screen; logged
    suspend fun run() {
        val current = settings.settings.value
        val activityInterval = current[SettingKeys.ACTIVITY_INTERVAL_SECONDS] * 1000L
        var estimating = synchronized(updatesLock) {
            trackingState.set(true)
            activityUpdates.start(activityInterval)
        }
        try {
            source.locs(current[SettingKeys.LOC_INTERVAL_SECONDS] * 1000L).collect {
                repository.save(it)
                // Android doesn't tell when the permission is granted. Without estimates GPS never rests, so locs keep coming to ask at.
                if (!estimating) estimating = activityUpdates.start(activityInterval)
                parkPins.lookSoon()
                backupRefresher.onLocSaved()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            log("Recording stopped: no permission", e)
            trackingState.fail(TrackingFailure.PermissionRevoked)
        } catch (e: Exception) {
            log("Recording stopped", e)
            trackingState.fail(TrackingFailure.LocationUnavailable)
        } finally {
            activityUpdates.stop()
            if (trackingState.failure.value == null) trackingState.set(false)
            parkPins.onTrackingStopped() // before the backup, so that it holds the last pin
            backupRefresher.onTrackingStopped()
        }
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
