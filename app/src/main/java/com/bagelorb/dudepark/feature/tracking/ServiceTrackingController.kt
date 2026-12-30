package com.bagelorb.dudepark.feature.tracking

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat

/** [TrackingController] that runs [TrackingService]. */
class ServiceTrackingController(private val context: Context) : TrackingController {
    override fun start() {
        try {
            ContextCompat.startForegroundService(context, Intent(context, TrackingService::class.java))
        } catch (e: IllegalStateException) { // ForegroundServiceStartNotAllowedException is one
            Log.w("TrackingService", "Not allowed to start", e)
            (context.applicationContext as TrackingHost).trackingState.fail(TrackingFailure.StartRefused)
            TrackingNotifications(context).hideProblem() // it can still give an earlier reason
        }
    }

    override fun stop() {
        context.startService(TrackingService.stopIntent(context))
    }

    override fun resume() {
        try {
            ContextCompat.startForegroundService(context, TrackingService.resumeIntent(context))
        } catch (e: IllegalStateException) {
            Log.w("TrackingService", "Not allowed to resume", e)
            (context.applicationContext as TrackingHost).trackingState.fail(TrackingFailure.NotResumed)
            TrackingNotifications(context).showNotResumed(TrackingService.tappedIntent(context))
        }
    }
}
