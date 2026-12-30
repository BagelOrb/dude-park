package com.bagelorb.dudepark.feature.tracking

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat

/** [TrackingController] that runs [TrackingService]. */
class ServiceTrackingController(private val context: Context) : TrackingController {
    override fun start() {
        ContextCompat.startForegroundService(context, Intent(context, TrackingService::class.java))
    }

    override fun stop() {
        context.startService(TrackingService.stopIntent(context))
    }

    override fun resume() {
        try {
            ContextCompat.startForegroundService(context, TrackingService.resumeIntent(context))
        } catch (e: IllegalStateException) { // ForegroundServiceStartNotAllowedException is one
            Log.w("TrackingService", "Not allowed to resume", e)
            (context.applicationContext as TrackingHost).trackingState.fail(TrackingFailure.NotResumed)
            TrackingNotifications(context).showNotResumed(TrackingService.tappedIntent(context))
        }
    }
}
