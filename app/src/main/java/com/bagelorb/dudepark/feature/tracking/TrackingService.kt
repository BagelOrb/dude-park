package com.bagelorb.dudepark.feature.tracking

import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground service of type `location` that only hosts the [LocationRecorder]: it shows the persistent notification and runs
 * the recorder while it lives. Start it while the app is visible. It is sticky: if Android ends the process, it creates the
 * service again, without an intent, and tracking resumes. The `Application` must be a [TrackingHost].
 */
class TrackingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val notifications by lazy { TrackingNotifications(this) }
    private var recording: Job? = null
    private var inForeground = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = when (intent?.action) {
        ACTION_STOP -> stopTracking()
        ACTION_NOTIFICATION_SWIPED -> showNotificationAgain()
        else -> track(resuming = intent == null)
    }

    private fun stopTracking(): Int {
        // A fresh instance (e.g. after the process died) hasn't called startForeground: if it was started
        // with startForegroundService that would crash, so enter the foreground first (best effort).
        if (!inForeground) enterForeground()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        return START_NOT_STICKY
    }

    private fun showNotificationAgain(): Int {
        // The swipe can arrive after Stop, and then creates a fresh service: that must not start tracking.
        if (recording?.isActive != true) {
            stopSelf()
            return START_NOT_STICKY
        }
        notifications.showAgain(trackingNotification())
        return START_STICKY
    }

    private fun track(resuming: Boolean): Int {
        if (!enterForeground()) {
            // Resuming: Android doesn't allow location from the background. Otherwise e.g. location permission revoked
            // just before the start (SecurityException on Android 14+).
            val reason = if (resuming) TrackingFailure.NotResumed else TrackingFailure.PermissionRevoked
            (application as TrackingHost).trackingState.fail(reason)
            if (resuming) notifications.showNotResumed()
            stopSelf()
            return START_NOT_STICKY
        }
        notifications.hideNotResumed()
        if (recording == null) recording = scope.launch { record() }
        return START_STICKY
    }

    @Suppress("TooGenericExceptionCaught") // the last line of defence: an uncaught error would end the process; logged and shown
    private suspend fun record() {
        val host = application as TrackingHost
        try {
            host.locationRecorder.run()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Recording crashed", e)
            host.trackingState.fail(TrackingFailure.LocationUnavailable)
        } finally {
            stopSelf()
        }
    }

    /** Returns false if the system refused to make this a foreground service. */
    // The location type constant only exists from API 29; ServiceCompat ignores the type below that.
    @SuppressLint("InlinedApi")
    private fun enterForeground(): Boolean = try {
        ServiceCompat.startForeground(
            this, TrackingNotifications.TRACKING_ID, trackingNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
        )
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

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun trackingNotification() = notifications.tracking(stop = toSelf(ACTION_STOP), swiped = toSelf(ACTION_NOTIFICATION_SWIPED))

    private fun toSelf(action: String) = Intent(this, TrackingService::class.java).setAction(action)

    private companion object {
        const val TAG = "TrackingService"
        const val ACTION_STOP = "com.bagelorb.dudepark.action.STOP_TRACKING"
        const val ACTION_NOTIFICATION_SWIPED = "com.bagelorb.dudepark.action.NOTIFICATION_SWIPED"
    }
}
