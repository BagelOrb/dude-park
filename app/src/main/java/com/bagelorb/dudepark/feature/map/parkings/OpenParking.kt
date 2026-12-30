package com.bagelorb.dudepark.feature.map.parkings

import android.content.Intent

/** Asks Home for the details of the parking with [pinId], or to [change its location][changesLocation] at once. */
data class OpenParking(val pinId: Long, val changesLocation: Boolean)

/** Has [this] intent for the app ask for [request], to be read by [openParkingOf]. */
internal fun Intent.asking(request: OpenParking): Intent =
    putExtra(EXTRA_PIN, request.pinId).putExtra(EXTRA_CHANGES_LOCATION, request.changesLocation)

/**
 * The parking that [intent] asks the app to open, or null if it asks for something else. One that the system replays when the app is
 * reopened from the recents list is ignored: the vehicle may be elsewhere by now.
 */
fun openParkingOf(intent: Intent): OpenParking? {
    if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0 || !intent.hasExtra(EXTRA_PIN)) return null
    return OpenParking(intent.getLongExtra(EXTRA_PIN, 0), intent.getBooleanExtra(EXTRA_CHANGES_LOCATION, false))
}

private const val EXTRA_PIN = "com.bagelorb.dudepark.extra.PIN"
private const val EXTRA_CHANGES_LOCATION = "com.bagelorb.dudepark.extra.CHANGES_LOCATION"
