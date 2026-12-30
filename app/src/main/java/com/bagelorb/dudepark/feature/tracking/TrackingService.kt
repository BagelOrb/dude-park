package com.bagelorb.dudepark.feature.tracking

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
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
 * the recorder until that has finished, also after *Stop*. Start it while the app is visible, or with [resumeIntent] after a restart. It
 * is sticky: if Android ends the process, it creates the service again, without an intent, and tracking resumes. It keeps the
 * [TrackingSwitch]. The `Application` must be a [TrackingHost].
 */
class TrackingService : Service() {
    /** Who or what has tracking start; [isResume] when it isn't the user. */
    private enum class Cause(val isResume: Boolean) {
        /** *Start* in the app, which shows what goes wrong itself. */
        User(false),

        /** A tap on the notification that says that tracking didn't resume. */
        Tap(false),

        /** Android recreated the service after ending the process. */
        Recreated(true),

        /** The phone restarted or the app was updated. */
        Restart(true),
    }

    private val host get() = application as TrackingHost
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
            ACTION_RESUME -> resumeAfterRestart()
            ACTION_TAPPED -> track(Cause.Tap)
            else -> track(if (intent == null) Cause.Recreated else Cause.User)
        }
    }

    /**
     * The app was swiped from the recent apps: tracking goes on. If Android ended the process around then, it recreates the
     * service with this call instead of [onStartCommand], so this has to resume too.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (recording == null && !leaving) track(Cause.Recreated)
    }

    /** Ends the service, once a recording has finished, and returns the start mode that keeps Android from recreating it. */
    private fun leave(): Int {
        leaving = true
        if (ending?.isCompleted != false) stopSelf(lastStartId) // else [ending] does it
        return START_NOT_STICKY
    }

    private fun stopTracking(): Int {
        host.trackingSwitch.isOn = false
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

    /** Every way out enters the foreground, or tries to: Android ends an app that doesn't after having the service started for that. */
    private fun resumeAfterRestart(): Int = when {
        !host.trackingSwitch.isOn -> { // stopped after the resume was asked for
            enterForeground()
            stopTracking()
        }
        recording?.isActive == true && host.trackingState.lastFailure == null -> {
            enterForeground() // a refusal is no reason to end what works
            START_STICKY
        }
        else -> track(Cause.Restart)
    }

    private fun track(cause: Cause): Int {
        if (!cause.isResume) host.trackingSwitch.isOn = true // whatever happens next: only Stop says otherwise
        if (!host.trackingSwitch.isOn) return stopTracking() // Android recreated what the user had stopped
        if (!enterForeground() || getsNoLocs(cause)) {
            val reason = refusalOf(cause)
            host.trackingState.fail(reason)
            val wasRecording = recording?.isActive == true
            recording?.cancel()
            when {
                // After a tap that didn't help, the next one opens the app.
                cause.isResume && reason == TrackingFailure.NotResumed -> notifications.showNotResumed(tappedIntent(this))
                cause != Cause.User || wasRecording -> notifications.showStopped(reason)
                else -> notifications.hideProblem() // it can still give an earlier reason
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            return leave()
        }
        notifications.hideProblem()
        leaving = false
        val hasFailed = host.trackingState.lastFailure != null
        if (recording?.isActive != true || hasFailed) startRecording(cause.isResume)
        return START_STICKY
    }

    /**
     * Why Android refused the service. What it throws doesn't tell: a `SecurityException` can be about the permission or about coming
     * from the background. Location can be revoked just before the start; that also ends the process, so a resume can meet it too.
     */
    private fun refusalOf(cause: Cause) = when {
        !mayUse(Manifest.permission.ACCESS_FINE_LOCATION) -> TrackingFailure.PermissionRevoked
        cause == Cause.User -> TrackingFailure.StartRefused
        else -> TrackingFailure.NotResumed
    }

    /** Records, and ends the service after that, unless tracking was started again meanwhile. Says so if the recording failed. */
    private fun startRecording(isResumed: Boolean) {
        recording?.cancel() // one that failed can still be busy with the pins and the backup; it finishes those
        host.trackingState.forgetFailure()
        val job = scope.launch { record(isResumed) }
        val earlier = ending
        recording = job
        ending = scope.launch(Dispatchers.Main) {
            job.join()
            if (!job.isCancelled) host.outlastRestart()
            if (recording === job && !job.isCancelled && !leaving) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                host.trackingState.lastFailure?.let(notifications::showStopped)
            }
            earlier?.join()
            if (recording === job) stopSelf(lastStartId)
        }
    }

    @Suppress("TooGenericExceptionCaught") // the last line of defence: an uncaught error would end the process; logged and shown
    private suspend fun record(isResumed: Boolean) {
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
            // After a failure the rest can fail too, such as the last pin in a closed database: the first reason is the real one.
            if (host.trackingState.lastFailure == null) host.trackingState.fail(TrackingFailure.LocationUnavailable)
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

    /**
     * Whether Android lets the service run but would give it no locs: Android 11 to 13 do so after a restart, unless the app is visible or
     * may use location in the background. Later versions refuse the service instead.
     */
    private fun getsNoLocs(cause: Cause): Boolean =
        cause == Cause.Restart && Build.VERSION.SDK_INT in Build.VERSION_CODES.R..Build.VERSION_CODES.TIRAMISU &&
            !mayUse(Manifest.permission.ACCESS_BACKGROUND_LOCATION) && !isAppVisible()

    /** A foreground service alone gives the process a lower importance than this. */
    private fun isAppVisible() =
        RunningAppProcessInfo().also(ActivityManager::getMyMemoryState).importance == RunningAppProcessInfo.IMPORTANCE_FOREGROUND

    private fun mayUse(permission: String) = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun trackingNotification() = notifications.tracking(stop = toSelf(ACTION_STOP), swiped = toSelf(ACTION_NOTIFICATION_SWIPED))

    private fun toSelf(action: String) = Intent(this, TrackingService::class.java).setAction(action)

    companion object {
        /** Asks the service to stop. Unlike `Context.stopService` this lets it finish the recording first. */
        fun stopIntent(context: Context): Intent = Intent(context, TrackingService::class.java).setAction(ACTION_STOP)

        /** Has the service go on after a reboot or an update of the app, if the user hasn't stopped it meanwhile. */
        internal fun resumeIntent(context: Context): Intent = Intent(context, TrackingService::class.java).setAction(ACTION_RESUME)

        /** What a tap on the notification about a refused resume sends: a start that tells of its failure in a notification. */
        internal fun tappedIntent(context: Context): Intent = Intent(context, TrackingService::class.java).setAction(ACTION_TAPPED)

        private const val ANY_START = -1
        private const val TAG = "TrackingService"
        private const val ACTION_STOP = "com.bagelorb.dudepark.action.STOP_TRACKING"
        private const val ACTION_RESUME = "com.bagelorb.dudepark.action.RESUME_TRACKING"
        private const val ACTION_TAPPED = "com.bagelorb.dudepark.action.START_TRACKING_TAPPED"
        private const val ACTION_NOTIFICATION_SWIPED = "com.bagelorb.dudepark.action.NOTIFICATION_SWIPED"
    }
}
