package com.bagelorb.dudepark.feature.tracking

import android.Manifest
import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * Foreground service of type `location` that only hosts the [LocationRecorder]: it shows the persistent notification and runs
 * the recorder until that has finished, also after *Stop*. Start it while the app is visible. It is sticky: if Android ends the
 * process, it creates the service again, without an intent, and tracking resumes. The `Application` must be a [TrackingHost].
 */
class TrackingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val notifications by lazy { TrackingNotifications(this) }
    private var recording: Job? = null

    /** Waits for [recording] and all those before it, which can still be saving, and then ends the service. */
    private var ending: Job? = null
    private var inForeground = false

    /** This instance asked to be stopped; it still gets the calls that were already queued. */
    private var leaving = false

    /** The id of the newest call of [onStartCommand]: stopping with it leaves alone a start that is still on its way. */
    private var lastStartId = ANY_START

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        return when (intent?.action) {
            ACTION_STOP -> stopTracking()
            ACTION_NOTIFICATION_SWIPED -> showNotificationAgain()
            else -> track(resuming = intent == null)
        }
    }

    /**
     * The app was swiped from the recent apps: tracking goes on. If Android ended the process around then, it recreates the
     * service with this call instead of [onStartCommand], so this has to resume too.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (recording == null && !leaving) track(resuming = true)
    }

    /** Ends the service, once a recording has finished, and returns the start mode that keeps Android from recreating it. */
    private fun leave(): Int {
        leaving = true
        if (ending?.isCompleted != false) stopSelf(lastStartId) // else [ending] does it
        return START_NOT_STICKY
    }

    private fun stopTracking(): Int {
        // A fresh instance (e.g. after the process died) hasn't called startForeground: if it was started
        // with startForegroundService that would crash, so enter the foreground first (best effort).
        if (!inForeground) enterForeground()
        recording?.cancel() // now, not in onDestroy: a swipe of the notification may be next in line
        stopForeground(STOP_FOREGROUND_REMOVE)
        notifications.hideProblem()
        return leave()
    }

    private fun showNotificationAgain(): Int {
        // The swipe can arrive after Stop, and then creates a fresh service: that must not start tracking.
        if (recording?.isActive != true) {
            return leave()
        }
        notifications.showAgain(trackingNotification())
        return START_STICKY
    }

    private fun track(resuming: Boolean): Int {
        if (!enterForeground()) {
            // E.g. location permission revoked just before the start (SecurityException on Android 14+); that also ends the
            // process, so a resume can meet it too. A resume with permission was refused for coming from the background.
            val reason = if (resuming && mayUseLocation()) TrackingFailure.NotResumed else TrackingFailure.PermissionRevoked
            (application as TrackingHost).trackingState.fail(reason)
            val wasRecording = recording?.isActive == true
            recording?.cancel()
            if (resuming || wasRecording) notifications.showStopped(reason)
            stopForeground(STOP_FOREGROUND_REMOVE)
            return leave()
        }
        notifications.hideProblem()
        leaving = false
        val hasFailed = (application as TrackingHost).trackingState.failure.value != null
        if (recording?.isActive != true || hasFailed) startRecording(resuming)
        return START_STICKY
    }

    /** Records, and ends the service after that, unless tracking was started again meanwhile. Says so if the recording failed. */
    private fun startRecording(isResumed: Boolean) {
        recording?.cancel() // one that failed can still be busy with the pins and the backup; it finishes those
        val job = scope.launch { record(isResumed) }
        val earlier = ending
        recording = job
        ending = scope.launch(Dispatchers.Main) {
            job.join()
            if (!job.isCancelled) (application as TrackingHost).outlastRestart()
            if (recording === job && !job.isCancelled && !leaving) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                (application as TrackingHost).trackingState.failure.value?.let(notifications::showStopped)
            }
            earlier?.join()
            if (recording === job) stopSelf(lastStartId)
        }
    }

    @Suppress("TooGenericExceptionCaught") // the last line of defence: an uncaught error would end the process; logged and shown
    private suspend fun record(isResumed: Boolean) {
        val host = application as TrackingHost
        val locsBefore = host.trackingState.savedLocs.value
        try {
            coroutineScope {
                val watch = launch {
                    launch(Dispatchers.Main) {
                        // there, it never comes after a Stop
                        host.trackingState.blindness.collect { report(it, worked = host.trackingState.savedLocs.value != locsBefore) }
                    }
                    host.blindWatch.run(isResumed)
                }
                host.locationRecorder.run()
                watch.cancel()
            }
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive() // else it was stopped; a closed database also throws a CancellationException
            Log.e(TAG, "Recording crashed", e)
            host.trackingState.fail(TrackingFailure.LocationUnavailable)
        }
    }

    private fun report(blindness: Blindness?, worked: Boolean) =
        if (blindness == null) notifications.hideProblem() else notifications.showBlind(blindness, worked)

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

    private fun mayUseLocation() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun trackingNotification() = notifications.tracking(stop = toSelf(ACTION_STOP), swiped = toSelf(ACTION_NOTIFICATION_SWIPED))

    private fun toSelf(action: String) = Intent(this, TrackingService::class.java).setAction(action)

    companion object {
        /** Asks the service to stop. Unlike `Context.stopService` this lets it finish the recording first. */
        fun stopIntent(context: Context): Intent = Intent(context, TrackingService::class.java).setAction(ACTION_STOP)

        private const val ANY_START = -1
        private const val TAG = "TrackingService"
        private const val ACTION_STOP = "com.bagelorb.dudepark.action.STOP_TRACKING"
        private const val ACTION_NOTIFICATION_SWIPED = "com.bagelorb.dudepark.action.NOTIFICATION_SWIPED"
    }
}
