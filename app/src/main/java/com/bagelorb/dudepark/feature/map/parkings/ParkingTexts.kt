package com.bagelorb.dudepark.feature.map.parkings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.ui.PinIcon
import com.bagelorb.dudepark.core.ui.formatNumber
import com.bagelorb.dudepark.domain.parkings.LastTrip
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.isGuess
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.metersBetween
import java.time.Duration
import java.util.Locale
import kotlinx.coroutines.delay

/** What is parked there: the name the user gave it, or else its logo or its transport, with a question mark when that is a guess. */
@Composable
internal fun nameText(parking: Parking): String =
    nameText(parking.vehicle, parking.transport).let { if (parking.isGuess) stringResource(R.string.parking_guess, it) else it }

@Composable
internal fun nameText(vehicle: Vehicle?, transport: Transport?): String =
    LocalContext.current.nameText(vehicle, transport)

/** The same outside a screen, as are the others with a context. */
internal fun Context.nameText(vehicle: Vehicle?, transport: Transport?): String =
    vehicle?.name ?: PinIcon.find(vehicle?.icon)?.let { iconText(it) } ?: getString(kindOf(transport))

/** The number plate of what is parked there, if the user entered it. */
@Composable
internal fun PlateText(parking: Parking) {
    parking.vehicle?.plate?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
}

@StringRes
private fun kindOf(transport: Transport?): Int = when (transport) {
    Transport.VEHICLE -> R.string.parking_kind_vehicle
    Transport.BICYCLE -> R.string.parking_kind_bicycle
    null -> R.string.parking_kind_mark
}

/** "2 hours ago, 14:32"; it stays right while it is on screen. */
@Composable
internal fun agoText(timeMillis: Long): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(DateUtils.MINUTE_IN_MILLIS / 2)
            now = System.currentTimeMillis()
        }
    }
    val context = LocalContext.current
    return remember(timeMillis, now) {
        DateUtils.getRelativeDateTimeString(context, timeMillis, DateUtils.MINUTE_IN_MILLIS, DateUtils.WEEK_IN_MILLIS, 0).toString()
    }
}

/** "Tue 14:32", without the day when it is today; with the date when that is more than a week ago. */
@Composable
internal fun momentText(timeMillis: Long): String = LocalContext.current.momentText(timeMillis)

private fun Context.momentText(timeMillis: Long): String {
    val time = DateUtils.FORMAT_SHOW_TIME
    val flags = when {
        DateUtils.isToday(timeMillis) -> time
        System.currentTimeMillis() - timeMillis < DateUtils.WEEK_IN_MILLIS -> time or DateUtils.FORMAT_SHOW_WEEKDAY
        else -> time or DateUtils.FORMAT_SHOW_DATE
    }
    return DateUtils.formatDateTime(this, timeMillis, flags or DateUtils.FORMAT_ABBREV_ALL)
}

@Composable
internal fun clockText(timeMillis: Long): String =
    DateUtils.formatDateTime(LocalContext.current, timeMillis, DateUtils.FORMAT_SHOW_TIME)

/** How far [parking] is from where the phone was [last] seen, and when that was, as it may have moved on since. */
@Composable
internal fun distanceText(parking: Parking, last: Loc): String = LocalContext.current.distanceText(parking, last, R.string.parking_distance)

/** The same outside a screen, in the words of [format]. */
internal fun Context.distanceText(parking: Parking, last: Loc, @StringRes format: Int): String {
    val meters = metersBetween(parking.place, Place(last.latitude, last.longitude))
    return getString(format, metersText(meters), momentText(last.time.toEpochMilli()))
}

@Composable
internal fun metersText(meters: Double): String = LocalContext.current.metersText(meters)

private fun Context.metersText(meters: Double): String = if (meters < 1000) {
    getString(R.string.timeline_distance_m, meters.toInt())
} else {
    getString(R.string.timeline_distance_km, String.format(Locale.getDefault(), "%.1f", meters / 1000))
}

/** "Tue 14:02 – 14:32". */
@Composable
internal fun tripTimesText(trip: LastTrip): String =
    stringResource(R.string.parking_trip_when, momentText(trip.startMillis), clockText(trip.endMillis))

/** "30 min · 12.3 km". */
@Composable
internal fun tripLengthText(trip: LastTrip): String {
    val took = Duration.ofMillis(trip.endMillis - trip.startMillis)
    val duration = if (took.toHours() > 0) {
        stringResource(R.string.parking_hours, took.toHours(), took.toMinutes() % 60)
    } else {
        stringResource(R.string.parking_minutes, took.toMinutes())
    }
    return stringResource(R.string.parking_trip_about, duration, metersText(trip.meters))
}

/** "stayed 6 min", or null when it isn't known. */
@Composable
internal fun stayText(parking: Parking): String? = parking.stayed?.let { stayed ->
    if (stayed.toHours() > 0) {
        stringResource(R.string.parking_stayed_hours, stayed.toHours(), stayed.toMinutes() % 60)
    } else {
        stringResource(R.string.parking_stayed_minutes, stayed.toMinutes())
    }
}

/** The place for any maps app, with [label] at the pin. Plain numbers: a maps app needn't read an exponent. */
internal fun mapsUriOf(place: Place, label: String): Uri {
    val at = "${formatNumber(place.latitude)},${formatNumber(place.longitude)}"
    return "geo:$at?q=$at(${Uri.encode(label)})".toUri()
}

/** Hands the parking to the user's maps app, which knows the way. */
internal fun Context.navigateTo(parking: Parking) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, mapsUriOf(parking.place, getString(R.string.parking_navigate_label))))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.parking_no_maps_app, Toast.LENGTH_LONG).show()
    }
}
