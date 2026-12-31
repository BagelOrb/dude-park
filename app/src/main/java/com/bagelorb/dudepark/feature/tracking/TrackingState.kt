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

    /** The database failed, mostly while saving a loc, e.g. because the phone's storage is full. */
    StorageFailed,

    /** Android refused to run the service on a *Start* by the user, although precise location is allowed. */
    StartRefused,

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

    /** What to tell the user after tracking stopped because of an error; gone once they start it again. */
    val failure: StateFlow<TrackingFailure?> = _failure.asStateFlow()

    /** Like [failure], but it stays after [dismissFailure]: a recording that failed can still be finishing then. */
    @Volatile
    internal var lastFailure: TrackingFailure? = null
        private set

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
        if (tracking) forgetFailure()
        _isTracking.value = tracking
    }

    /** The user starts tracking again: an old [failure] is no news any more. */
    internal fun dismissFailure() {
        _failure.value = null
    }

    /** A new recording starts: nothing has gone wrong with it yet. */
    internal fun forgetFailure() {
        lastFailure = null
        dismissFailure()
    }

    /** Tracking is (or stays) off because of [reason], which is there before anybody can see that it is off. */
    internal fun fail(reason: TrackingFailure) {
        lastFailure = reason
        _failure.value = reason
        _isTracking.value = false
    }
}
