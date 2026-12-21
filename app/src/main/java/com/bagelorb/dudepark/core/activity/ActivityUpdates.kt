package com.bagelorb.dudepark.core.activity

/**
 * Switches Google's activity estimates on and off. While started, each estimate is delivered to the
 * activity estimate log (the Android implementation does that through a broadcast receiver), so the
 * seam has no result of its own. Both calls are idempotent and never throw: a missing permission or
 * missing Play Services just means no estimates arrive, and tracking goes on without them.
 */
interface ActivityUpdates {
    /** Estimates are requested every [intervalMillis]. */
    fun start(intervalMillis: Long)

    fun stop()
}
