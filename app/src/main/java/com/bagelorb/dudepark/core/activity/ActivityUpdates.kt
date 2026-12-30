package com.bagelorb.dudepark.core.activity

/**
 * Switches Google's activity estimates on and off. While started, each estimate is delivered to the
 * activity estimate log (the Android implementation does that through a broadcast receiver), so the
 * seam gives no estimates itself. Both calls are idempotent and never throw: a missing permission or
 * missing Play Services just means no estimates arrive, and tracking goes on without them.
 */
interface ActivityUpdates {
    /**
     * Requests estimates every [intervalMillis]. Returns false if the permission is missing: nothing was requested then, and a
     * later call can succeed.
     */
    fun start(intervalMillis: Long): Boolean

    fun stop()
}
