package com.bagelorb.dudepark.feature.tracking

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.bagelorb.dudepark.R

/** The notifications of [TrackingService]: the persistent one while tracking, and the one that says tracking couldn't resume. */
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

    /** Says that tracking has stopped and why; a tap opens the app. */
    fun showNotResumed(reason: TrackingFailure) {
        createChannel(PROBLEM_CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT, R.string.tracking_problem_channel_name)
        val text = context.getString(failureText(reason))
        val notification = NotificationCompat.Builder(context, PROBLEM_CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(context.getString(R.string.tracking_not_resumed_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()
        manager.notify(NOT_RESUMED_ID, notification)
    }

    fun hideNotResumed() = manager.cancel(NOT_RESUMED_ID)

    private fun createChannel(id: String, importance: Int, name: Int) {
        val channel = NotificationChannelCompat.Builder(id, importance).setName(context.getString(name)).build()
        NotificationManagerCompat.from(context).createNotificationChannel(channel)
    }

    // What the app's icon does: it brings an open task forward. Without a launcher activity the tap does nothing.
    // The package is cleared because the icon's intent has none, and before Android 14 that difference starts a second
    // MainActivity on top of e.g. a file picker. The component stays explicit.
    private fun openApp(): PendingIntent? = context.packageManager.getLaunchIntentForPackage(context.packageName)?.setPackage(null)?.let {
        PendingIntent.getActivity(context, 0, it, PENDING_FLAGS)
    }

    private fun toService(request: Int, intent: Intent): PendingIntent = PendingIntent.getService(context, request, intent, PENDING_FLAGS)

    companion object {
        const val TRACKING_ID = 1
        private const val NOT_RESUMED_ID = 2
        private const val STOP_REQUEST = 1
        private const val SWIPED_REQUEST = 2
        private const val TRACKING_CHANNEL = "tracking"
        private const val PROBLEM_CHANNEL = "tracking_problems"
        private const val PENDING_FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    }
}
