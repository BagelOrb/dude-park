package com.bagelorb.dudepark.feature.tracking

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Why tracking stopped by itself (as opposed to the user pressing Stop). */
enum class TrackingFailure {
    /** Fine location was revoked, or isn't allowed when the service starts. */
    PermissionRevoked,

    /** The location provider failed, e.g. Google Play Services is missing or refused the request. */
    LocationUnavailable,

    /** Android ended the app while tracking and then didn't let the service use location again. */
    NotResumed,
}

/**
 * Whether the app is recording locs right now, and why it stopped if it stopped by itself.
 * Written by [LocationRecorder] and [TrackingService], observed by the UI.
 */
class TrackingState {
    private val _isTracking = MutableStateFlow(false)
    val isTracking: StateFlow<Boolean> = _isTracking.asStateFlow()

    private val _failure = MutableStateFlow<TrackingFailure?>(null)

    /** Set when tracking stopped because of an error; cleared when tracking starts again. */
    val failure: StateFlow<TrackingFailure?> = _failure.asStateFlow()

    internal fun set(tracking: Boolean) {
        if (tracking) _failure.value = null
        _isTracking.value = tracking
    }

    /** Tracking is (or stays) off because of [reason]. */
    internal fun fail(reason: TrackingFailure) {
        _isTracking.value = false
        _failure.value = reason
    }
}
