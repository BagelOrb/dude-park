package com.bagelorb.dudepark.feature.tracking

import com.bagelorb.dudepark.core.data.LocationFixRepository
import com.bagelorb.dudepark.core.location.LocationSource

/**
 * Records the location log: stores every fix the [source] delivers. The foreground
 * [TrackingService] only hosts [run]; cancelling it stops the recording.
 */
class LocationRecorder(
    private val source: LocationSource,
    private val repository: LocationFixRepository,
    private val trackingState: TrackingState,
) {
    /** Suspends until cancelled (or the source fails), saving each fix; [TrackingState] is on meanwhile. */
    suspend fun run() {
        trackingState.set(true)
        try {
            source.fixes(INTERVAL_MILLIS).collect { repository.save(it) }
        } finally {
            trackingState.set(false)
        }
    }

    companion object {
        const val INTERVAL_MILLIS = 60_000L
    }
}
