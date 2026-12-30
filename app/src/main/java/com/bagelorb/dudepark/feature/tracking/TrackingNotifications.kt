package com.bagelorb.dudepark.feature.tracking

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.bagelorb.dudepark.R

/** The notifications of [TrackingService]: the persistent one while tracking, and the one that says that nothing is recorded. */
internal class TrackingNotifications(private val context: Context) {
    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    /** The persistent notification. Android 13+ lets the user swipe it away; [swiped] and [stop] then go to the service. */
    fun tracking(stop: Intent, swiped: Intent): Notification {
        createChannel(TRACKING_CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW, R.string.tracking_channel_name)
        return NotificationCompat.Builder(context, TRACKING_CHANNEL)
            .setSmallIcon(R.drawable.ic_pin_parking)
            .setContentTitle(context.getString(R.string.tracking_notification_title))
            .setContentIntent(openApp())
            .setDeleteIntent(toService(SWIPED_REQUEST, swiped))
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, context.getString(R.string.tracking_notification_stop), toService(STOP_REQUEST, stop))
            .build()
    }

    /** Shows [notification] again under the id the service runs with, so Android keeps it tied to the service. */
    fun showAgain(notification: Notification) = manager.notify(TRACKING_ID, notification)

    /** Says that tracking has stopped by itself and why; a tap opens the app. */
    fun showStopped(reason: TrackingFailure) =
        showProblem(R.string.tracking_not_resumed_title, failureText(reason), openApp(), untilTapped = true)

    /** Says that Android didn't let tracking resume. A tap sends [start] to the service, without opening the app. */
    fun showNotResumed(start: Intent) {
        val starting = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(context, START_REQUEST, start, PENDING_FLAGS)
        } else {
            toService(START_REQUEST, start)
        }
        showProblem(R.string.tracking_not_resumed_title, R.string.tracking_not_resumed_tap, starting, untilTapped = true)
    }

    /**
     * Says that tracking is on but records nothing, and what to do; a tap opens where that is done. It stays until [hideProblem].
     * It is silent when the recording [worked] before and only the locs stay away: mostly that is a garage or another place without
     * reception.
     */
    fun showBlind(blindness: Blindness, worked: Boolean) {
        val solution = when (blindness) {
            Blindness.LocationOff -> open(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            Blindness.NoBackgroundAccess -> open(appSettingsIntent(context))
            Blindness.NoLocs -> openTracking()
        }
        showProblem(
            R.string.tracking_blind_title, blindnessText(blindness), solution,
            untilTapped = false, isSilent = worked && blindness == Blindness.NoLocs,
        )
    }

    /** There is one at a time: each replaces the last. */
    private fun showProblem(
        @StringRes title: Int,
        @StringRes message: Int,
        solution: PendingIntent?,
        untilTapped: Boolean,
        isSilent: Boolean = false,
    ) {
        createChannel(PROBLEM_CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT, R.string.tracking_problem_channel_name)
        val text = context.getString(message)
        val notification = NotificationCompat.Builder(context, PROBLEM_CHANNEL)
            .setSmallIcon(R.drawable.ic_location_off)
            .setContentTitle(context.getString(title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(solution)
            .setAutoCancel(untilTapped)
            .setSilent(isSilent)
            .build()
        manager.notify(PROBLEM_ID, notification)
    }

    fun hideProblem() = manager.cancel(PROBLEM_ID)

    private fun createChannel(id: String, importance: Int, name: Int) {
        val channel = NotificationChannelCompat.Builder(id, importance).setName(context.getString(name)).build()
        NotificationManagerCompat.from(context).createNotificationChannel(channel)
    }

    // What the app's icon does: it brings an open task forward. Without a launcher activity the tap does nothing.
    // The package is cleared because the icon's intent has none, and before Android 14 that difference starts a second
    // MainActivity on top of e.g. a file picker. The component stays explicit.
    private fun openApp(): PendingIntent? = launcherIntent()?.let(::open)

    /** As [openApp], but what lies over the open activity, such as a file picker, is closed, so that the request goes to that activity. */
    private fun openTracking(): PendingIntent? =
        launcherIntent()?.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)?.askingForTracking()
            ?.let { open(it, TRACKING_SCREEN_REQUEST) }

    private fun launcherIntent(): Intent? = context.packageManager.getLaunchIntentForPackage(context.packageName)?.setPackage(null)

    /** Extras don't tell two pending intents apart, so one with extras has a [request] of its own. */
    private fun open(screen: Intent, request: Int = 0): PendingIntent = PendingIntent.getActivity(context, request, screen, PENDING_FLAGS)

    private fun toService(request: Int, intent: Intent): PendingIntent = PendingIntent.getService(context, request, intent, PENDING_FLAGS)

    companion object {
        const val TRACKING_ID = 1
        private const val PROBLEM_ID = 2
        private const val TRACKING_SCREEN_REQUEST = 1
        private const val STOP_REQUEST = 1
        private const val SWIPED_REQUEST = 2
        private const val START_REQUEST = 3
        private const val TRACKING_CHANNEL = "tracking"
        private const val PROBLEM_CHANNEL = "tracking_problems"
        private const val PENDING_FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    }
}
