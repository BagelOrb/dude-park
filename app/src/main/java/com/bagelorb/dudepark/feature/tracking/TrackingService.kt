package com.bagelorb.dudepark.feature.tracking

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.bagelorb.dudepark.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground service of type `location` that only hosts the [LocationRecorder]: it shows the
 * persistent notification and runs the recorder while it lives. Start it while the app is visible.
 * The `Application` must be a [TrackingHost].
 */
class TrackingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var recording: Job? = null
    private var inForeground = false

    override fun onBind(intent: Intent?): IBinder? = null

    @Suppress("TooGenericExceptionCaught") // the last line of defence: an uncaught error would end the process; logged and shown
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val host = application as TrackingHost
        val trackingState = host.trackingState
        if (intent?.action == ACTION_STOP) {
            // A fresh instance (e.g. after the process died) hasn't called startForeground: if it was started
            // with startForegroundService that would crash, so enter the foreground first (best effort).
            if (!inForeground) enterForeground()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!enterForeground()) {
            // E.g. location permission revoked just before the start (SecurityException on Android 14+).
            trackingState.fail(TrackingFailure.PermissionRevoked)
            stopSelf()
            return START_NOT_STICKY
        }
        if (recording == null) {
            val recorder = host.locationRecorder
            recording = scope.launch {
                try {
                    recorder.run()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Recording crashed", e)
                    trackingState.fail(TrackingFailure.LocationUnavailable)
                } finally {
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    /** Returns false if the system refused to make this a foreground service. */
    // The location type constant only exists from API 29; ServiceCompat ignores the type below that.
    @SuppressLint("InlinedApi")
    private fun enterForeground(): Boolean {
        createChannel()
        return try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            inForeground = true
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "Not allowed to start in the foreground", e)
            false
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException (API 31+) is an IllegalStateException.
            Log.w(TAG, "Not allowed to start in the foreground", e)
            false
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        val channel = NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
            .setName(getString(R.string.tracking_channel_name))
            .build()
        NotificationManagerCompat.from(this).createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        // What the app's icon does: it brings an open task forward. Without a launcher activity the tap does nothing.
        // The package is cleared because the icon's intent has none, and before Android 14 that difference starts a second
        // MainActivity on top of e.g. a file picker. The component stays explicit.
        val open = packageManager.getLaunchIntentForPackage(packageName)?.setPackage(null)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val stop = PendingIntent.getService(
            this, 1, Intent(this, TrackingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(getString(R.string.tracking_notification_title))
            .setContentIntent(open)
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(R.string.tracking_notification_stop), stop)
            .build()
    }

    private companion object {
        const val TAG = "TrackingService"
        const val CHANNEL_ID = "tracking"
        const val NOTIFICATION_ID = 1
        const val ACTION_STOP = "com.bagelorb.dudepark.action.STOP_TRACKING"
    }
}
