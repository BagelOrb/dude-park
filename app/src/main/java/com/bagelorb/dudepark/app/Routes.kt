package com.bagelorb.dudepark.app

import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.spots.SpotSource
import com.bagelorb.dudepark.feature.account.SettingsPage

/** The destinations. [HOME] is the root; every other one lies on top of what it was opened from. */
object Routes {
    const val HOME = "home"
    const val ADD_VEHICLE = "add-vehicle"
    const val HISTORY = "history"
    const val SPOT_ARGUMENT = "source"
    const val SPOT = "spot/{$SPOT_ARGUMENT}"
    const val SETTINGS = "settings"
    const val TRACKING = "tracking"
    const val DATA = "data"
    const val ABOUT = "about"
    const val GPS_CHECK = "gps-check"
    const val BATTERY = "battery"
    const val RAW_MAP = "raw-map"
    const val RAW_TIMELINE = "raw-timeline"

    /** The two views of the raw data, which show an opened export and one switches between. */
    val RAW_DATA = setOf(RAW_MAP, RAW_TIMELINE)

    fun settingsPage(page: SettingsPage) = "settings-${page.name.lowercase()}"

    fun spot(source: SpotSource) = "spot/${spotArgument(source)}"
}

/** [source] as one piece of a route; it holds all there is to know, so the details can be opened again after the app was closed. */
internal fun spotArgument(source: SpotSource): String = when (source) {
    is SpotSource.Pin -> "pin_${source.id}"
    is SpotSource.Mark -> "mark_${source.id}"
    is SpotSource.RideEnd -> with(source.place) {
        listOfNotNull("ride", source.transport, source.timeMillis, latitude, longitude, accuracyMeters).joinToString("_")
    }
}

/** The inverse of [spotArgument]. */
internal fun spotSourceOf(argument: String): SpotSource {
    val parts = argument.split("_")
    return when (parts[0]) {
        "pin" -> SpotSource.Pin(parts[1].toLong())
        "mark" -> SpotSource.Mark(parts[1].toLong())
        else -> {
            val place = Place(parts[3].toDouble(), parts[4].toDouble(), parts.getOrNull(5)?.toFloat())
            SpotSource.RideEnd(Transport.valueOf(parts[1]), parts[2].toLong(), place)
        }
    }
}
