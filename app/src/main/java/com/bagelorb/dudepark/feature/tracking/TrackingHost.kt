package com.bagelorb.dudepark.feature.tracking

/** What [TrackingService] needs. The `Application` implements it, because Android creates the service. */
interface TrackingHost {
    val trackingState: TrackingState
    val locationRecorder: LocationRecorder
    val blindWatch: BlindWatch
}
