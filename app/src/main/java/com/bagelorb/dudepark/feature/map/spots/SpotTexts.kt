package com.bagelorb.dudepark.feature.map.spots

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.widget.Toast
import androidx.annotation.StringRes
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
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.ui.formatNumber
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.metersBetween
import com.bagelorb.dudepark.domain.spots.LastTrip
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
import java.time.Duration
import java.util.Locale
import kotlinx.coroutines.delay

/** What the app claims about [spot]: a pin is a guess and says so, a mark is what the user said. */
@StringRes
internal fun titleOf(spot: ParkingSpot): Int = when {
    spot.leftMillis != null -> R.string.spot_title_left
    spot.source is SpotSource.Mark -> R.string.spot_title_mark
    spot.source is SpotSource.RideEnd -> R.string.spot_title_possible
    spot.transport == Transport.BICYCLE -> R.string.spot_title_bicycle
    else -> R.string.spot_title_vehicle
}

/** What is parked there: the name the user gave it, or else its transport. */
@Composable
internal fun nameText(spot: ParkingSpot): String = nameText(spot.vehicle, spot.transport)

@Composable
internal fun nameText(vehicle: Vehicle?, transport: Transport?): String = vehicle?.name ?: stringResource(kindOf(transport))

@StringRes
private fun kindOf(transport: Transport?): Int = when (transport) {
    Transport.VEHICLE -> R.string.spot_kind_vehicle
    Transport.BICYCLE -> R.string.spot_kind_bicycle
    null -> R.string.spot_kind_mark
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
internal fun momentText(timeMillis: Long): String {
    val time = DateUtils.FORMAT_SHOW_TIME
    val flags = when {
        DateUtils.isToday(timeMillis) -> time
        System.currentTimeMillis() - timeMillis < DateUtils.WEEK_IN_MILLIS -> time or DateUtils.FORMAT_SHOW_WEEKDAY
        else -> time or DateUtils.FORMAT_SHOW_DATE
    }
    return DateUtils.formatDateTime(LocalContext.current, timeMillis, flags or DateUtils.FORMAT_ABBREV_ALL)
}

@Composable
internal fun clockText(timeMillis: Long): String =
    DateUtils.formatDateTime(LocalContext.current, timeMillis, DateUtils.FORMAT_SHOW_TIME)

/** How far [spot] is from where the phone was [last] seen, and when that was, as it may have moved on since. */
@Composable
internal fun distanceText(spot: ParkingSpot, last: Loc): String {
    val meters = metersBetween(spot.place, Place(last.latitude, last.longitude))
    return stringResource(R.string.spot_distance, metersText(meters), momentText(last.time.toEpochMilli()))
}

@Composable
internal fun metersText(meters: Double): String = if (meters < 1000) {
    stringResource(R.string.timeline_distance_m, meters.toInt())
} else {
    stringResource(R.string.timeline_distance_km, String.format(Locale.getDefault(), "%.1f", meters / 1000))
}

/** "Tue 14:02 – 14:32". */
@Composable
internal fun tripTimesText(trip: LastTrip): String =
    stringResource(R.string.spot_trip_when, momentText(trip.startMillis), clockText(trip.endMillis))

/** "30 min · 12.3 km". */
@Composable
internal fun tripLengthText(trip: LastTrip): String {
    val took = Duration.ofMillis(trip.endMillis - trip.startMillis)
    val duration = if (took.toHours() > 0) {
        stringResource(R.string.spot_hours, took.toHours(), took.toMinutes() % 60)
    } else {
        stringResource(R.string.spot_minutes, took.toMinutes())
    }
    return stringResource(R.string.spot_trip_about, duration, metersText(trip.meters))
}

/** "stayed 6 min", or null when it isn't known. */
@Composable
internal fun stayText(spot: ParkingSpot): String? = spot.stayed?.let { stayed ->
    if (stayed.toHours() > 0) {
        stringResource(R.string.spot_stayed_hours, stayed.toHours(), stayed.toMinutes() % 60)
    } else {
        stringResource(R.string.spot_stayed_minutes, stayed.toMinutes())
    }
}

@StringRes
internal fun storyText(activityClass: ActivityClass): Int = when (activityClass) {
    ActivityClass.VEHICLE -> R.string.spot_story_vehicle
    ActivityClass.BICYCLE -> R.string.spot_story_bicycle
    ActivityClass.ON_FOOT -> R.string.spot_story_on_foot
    ActivityClass.STILL -> R.string.spot_story_still
}

/** The place for any maps app, with [label] at the pin. Plain numbers: a maps app needn't read an exponent. */
internal fun mapsUriOf(place: Place, label: String): Uri {
    val at = "${formatNumber(place.latitude)},${formatNumber(place.longitude)}"
    return "geo:$at?q=$at(${Uri.encode(label)})".toUri()
}

/** Hands the spot to the user's maps app, which knows the way. */
internal fun Context.navigateTo(spot: ParkingSpot) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, mapsUriOf(spot.place, getString(R.string.spot_navigate_label))))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.spot_no_maps_app, Toast.LENGTH_LONG).show()
    }
}
