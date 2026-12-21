package com.bagelorb.dudepark.feature.tracking

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

/** [TrackingController] that runs [TrackingService]. */
class ServiceTrackingController(private val context: Context) : TrackingController {
    override fun start() {
        ContextCompat.startForegroundService(context, Intent(context, TrackingService::class.java))
    }

    override fun stop() {
        context.stopService(Intent(context, TrackingService::class.java))
    }
}
