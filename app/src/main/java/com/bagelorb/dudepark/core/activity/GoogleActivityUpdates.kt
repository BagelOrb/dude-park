package com.bagelorb.dudepark.core.activity

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.google.android.gms.location.ActivityRecognition

/**
 * [ActivityUpdates] on Google Play Services' `ActivityRecognitionClient`: an estimate at the requested interval,
 * delivered to [receiver] (a manifest-registered, non-exported `BroadcastReceiver`). [isPermitted] tells whether the activity
 * permission is granted now.
 */
class GoogleActivityUpdates(
    context: Context,
    private val receiver: Class<*>,
    private val isPermitted: () -> Boolean,
) : ActivityUpdates {
    private val appContext = context.applicationContext
    private val client = ActivityRecognition.getClient(appContext)

    @Suppress("TooGenericExceptionCaught") // Play services is closed source and tracking goes on without estimates; logged
    override fun start(intervalMillis: Long): Boolean {
        if (!isPermitted()) return false
        try {
            client.requestActivityUpdates(intervalMillis, pendingIntent())
                .addOnFailureListener { Log.w(TAG, "Activity updates were refused", it) }
        } catch (e: SecurityException) {
            Log.w(TAG, "No permission for activity updates", e)
            return false
        } catch (e: RuntimeException) {
            Log.w(TAG, "Activity updates unavailable", e)
        }
        return true
    }

    @Suppress("TooGenericExceptionCaught") // as for start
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
        val intent = Intent(appContext, receiver)
        return PendingIntent.getBroadcast(appContext, REQUEST_CODE, intent, PendingIntent.FLAG_UPDATE_CURRENT or mutable)
    }

    companion object {
        private const val REQUEST_CODE = 2
        private const val TAG = "ActivityUpdates"
    }
}
