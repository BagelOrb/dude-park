package com.bagelorb.dudepark.feature.tracking

/** Starts and stops the foreground tracking service. */
interface TrackingController {
    /** Only call it while the app is visible. */
    fun start()

    /** Only call it while the app is visible. */
    fun stop()

    /** Starts again what the user had started before a reboot or an update of the app. Says so in a notification if Android refuses. */
    fun resume()
}
