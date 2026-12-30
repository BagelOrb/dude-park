package com.bagelorb.dudepark.feature.tracking

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Why tracking stopped by itself (as opposed to the user pressing Stop). */
enum class TrackingFailure {
    /** Fine location was revoked, or isn't allowed when the service starts. */
    PermissionRevoked,

    /** The location provider failed, e.g. Google Play Services is missing or refused the request. */
    LocationUnavailable,

    /** Android ended the app while tracking, or it or the phone restarted, and then didn't let the service use location again. */
    NotResumed,
}

/** Why nothing is recorded although tracking is on. */
enum class Blindness {
    /** Location is switched off in the system. */
    LocationOff,

    /** No locs come in after Android restarted the recording, and it may not use location in the background. */
    NoBackgroundAccess,

    /** No locs come in, for want of reception or for another reason that the app can't know. */
    NoLocs,
}

/**
 * Whether the app is recording locs right now, and why it stopped if it stopped by itself.
 * Written by [LocationRecorder], [BlindWatch] and [TrackingService], observed by the UI.
 */
class TrackingState {
    private val _isTracking = MutableStateFlow(false)
    val isTracking: StateFlow<Boolean> = _isTracking.asStateFlow()

    private val _failure = MutableStateFlow<TrackingFailure?>(null)

    /** Set when tracking stopped because of an error; cleared when tracking starts again. */
    val failure: StateFlow<TrackingFailure?> = _failure.asStateFlow()

    private val _blindness = MutableStateFlow<Blindness?>(null)

    /** Set while tracking is on but records nothing; null again once it does, or when tracking stops. */
    val blindness: StateFlow<Blindness?> = _blindness.asStateFlow()

    private val _savedLocs = MutableStateFlow(0)

    /** How many locs were saved since the app started: a change says that recording works. */
    val savedLocs: StateFlow<Int> = _savedLocs.asStateFlow()

    internal fun onLocSaved() = _savedLocs.update { it + 1 }

    internal fun setBlindness(blindness: Blindness?) {
        _blindness.value = blindness
    }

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
