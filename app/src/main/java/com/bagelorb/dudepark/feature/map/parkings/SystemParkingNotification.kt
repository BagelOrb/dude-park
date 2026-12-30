package com.bagelorb.dudepark.feature.map.parkings

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.parkings.Announced
import com.bagelorb.dudepark.core.parkings.ParkingNotification
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.parkings.isGuess

/**
 * Shows it with Android, on a channel of its own. Android shows nothing without the notification permission, which is asked for when
 * tracking is started and not here.
 */
class SystemParkingNotification(private val context: Context) : ParkingNotification {
    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    override val announced: Announced?
        get() = manager.activeNotifications.firstOrNull { it.tag == TAG && it.id == ID }
            ?.notification?.extras?.takeIf { PIN in it.keySet() }?.let { Announced(it.getLong(PIN), it.getBoolean(HEARD)) }

    override fun show(parking: Parking, latest: Loc?, quiet: Boolean, isHeard: Boolean) {
        val pinId = (parking.source as? ParkingSource.Pin)?.id ?: return
        val channel = NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
            .setName(context.getString(R.string.parking_channel_name)).build()
        NotificationManagerCompat.from(context).createNotificationChannel(channel)
        val details = opening(OpenParking(pinId, changesLocation = false), DETAILS_REQUEST)
        val change = opening(OpenParking(pinId, changesLocation = true), CHANGE_REQUEST)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_pin_parking)
            .setContentTitle(titleOf(parking))
            .setContentText(latest?.let { context.distanceText(parking, it, awayOf(parking)) })
            .setWhen(parking.timeMillis)
            .setShowWhen(true)
            .setContentIntent(details)
            .addAction(0, context.getString(R.string.change_location), change)
            .setAutoCancel(true)
            .setSilent(quiet)
            .addExtras(
                Bundle().apply {
                    putLong(PIN, pinId)
                    putBoolean(HEARD, isHeard)
                },
            )
            .build()
        manager.notify(TAG, ID, notification)
    }

    override fun hide() = manager.cancel(TAG, ID)

    /** Of a guess only the trip is known: it can have been a bus. */
    private fun titleOf(parking: Parking): String = when {
        !parking.isGuess -> context.getString(R.string.parking_notification_title, context.nameText(parking.vehicle, parking.transport))
        parking.transport == Transport.BICYCLE -> context.getString(R.string.parking_notification_ride_ended)
        else -> context.getString(R.string.parking_notification_drive_ended)
    }

    /** The title of a guess is about the trip, so its text says what is that far away. */
    private fun awayOf(parking: Parking): Int =
        if (parking.isGuess) R.string.parking_notification_guess_away else R.string.parking_notification_away

    /**
     * The app's own icon with a [request] on top, so that Android takes it for the same task. What lies over the open activity, such as
     * a file picker, is closed: the request goes to the activity that is there and not to a second one.
     */
    private fun opening(request: OpenParking, code: Int): PendingIntent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.setPackage(null)?.let {
            it.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).asking(request)
            PendingIntent.getActivity(context, code, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

    private companion object {
        const val CHANNEL = "parkings"

        /** Keeps the number apart from those of other notifications. */
        const val TAG = "parking"
        const val ID = 1
        const val PIN = "pin"
        const val HEARD = "heard"

        // Extras don't tell two pending intents apart; 0 is the tracking notification's.
        const val DETAILS_REQUEST = 101
        const val CHANGE_REQUEST = 102
    }
}
