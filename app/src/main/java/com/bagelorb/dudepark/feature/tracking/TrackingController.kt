package com.bagelorb.dudepark.feature.tracking

/** Starts and stops the foreground tracking service. Only call [start] while the app is visible. */
interface TrackingController {
    fun start()

    fun stop()
}
