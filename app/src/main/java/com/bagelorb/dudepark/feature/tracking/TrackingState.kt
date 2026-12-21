package com.bagelorb.dudepark.feature.tracking

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether the app is recording fixes right now. Written by [LocationRecorder], observed by the UI. */
class TrackingState {
    private val _isTracking = MutableStateFlow(false)
    val isTracking: StateFlow<Boolean> = _isTracking.asStateFlow()

    internal fun set(tracking: Boolean) {
        _isTracking.value = tracking
    }
}
