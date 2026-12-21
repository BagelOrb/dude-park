package com.bagelorb.dudepark.core.activity

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.google.android.gms.location.ActivityRecognition

/**
 * [ActivityUpdates] on Google Play Services' `ActivityRecognitionClient`: an estimate about every minute,
 * delivered to [receiver] (a manifest-registered, non-exported `BroadcastReceiver`).
 */
class GoogleActivityUpdates(context: Context, private val receiver: Class<*>) : ActivityUpdates {
    private val appContext = context.applicationContext
    private val client = ActivityRecognition.getClient(appContext)

    override fun start() {
        try {
            client.requestActivityUpdates(INTERVAL_MILLIS, pendingIntent())
                .addOnFailureListener { Log.w(TAG, "Activity updates were refused", it) }
        } catch (e: SecurityException) {
            Log.w(TAG, "No permission for activity updates", e)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Activity updates unavailable", e)
        }
    }

    override fun stop() {
        try {
            client.removeActivityUpdates(pendingIntent())
                .addOnFailureListener { Log.w(TAG, "Activity updates could not be removed", it) }
        } catch (e: SecurityException) {
            Log.w(TAG, "No permission to remove activity updates", e)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Activity updates could not be removed", e)
        }
    }

    // Play Services fills the result into the intent, so the PendingIntent must be mutable on Android 12+.
    private fun pendingIntent(): PendingIntent {
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(appContext, REQUEST_CODE, Intent(appContext, receiver), PendingIntent.FLAG_UPDATE_CURRENT or mutable)
    }

    companion object {
        const val INTERVAL_MILLIS = 60_000L
        private const val REQUEST_CODE = 2
        private const val TAG = "ActivityUpdates"
    }
}
