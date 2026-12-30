package com.bagelorb.dudepark.feature.tracking

/** What [TrackingService] needs. The `Application` implements it, because Android creates the service. */
interface TrackingHost {
    val trackingState: TrackingState
    val trackingSwitch: TrackingSwitch
    val locationRecorder: LocationRecorder
    val blindWatch: BlindWatch

    /**
     * Suspends while the app may be about to restart itself. After a recording that failed, so that the restart resumes it instead of
     * finding a service that has ended, and nobody is told of a failure that is over a moment later.
     */
    suspend fun outlastRestart()
}
