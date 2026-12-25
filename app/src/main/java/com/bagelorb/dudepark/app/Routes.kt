package com.bagelorb.dudepark.app

import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.timeFilterOf
import com.bagelorb.dudepark.core.settings.toSettingValues
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.spots.SpotSource
import com.bagelorb.dudepark.feature.account.SettingsPage
import java.time.Clock
import java.time.Instant

/** The destinations. [HOME] is the root; every other one lies on top of what it was opened from. */
object Routes {
    const val HOME = "home"
    const val HISTORY = "history"
    const val SPOT_ARGUMENT = "source"
    const val SPOT = "spot/{$SPOT_ARGUMENT}"
    const val PIN_ARGUMENT = "pin"
    const val VEHICLE = "vehicle/{$PIN_ARGUMENT}"
    const val SETTINGS = "settings"
    const val TRACKING = "tracking"
    const val DATA = "data"
    const val ABOUT = "about"
    const val GPS_CHECK = "gps-check"
    const val RAW_MAP = "raw-map"
    const val RAW_TIMELINE = "raw-timeline"

    /** The two views of the raw data, which show an opened export and one switches between. */
    val RAW_DATA = setOf(RAW_MAP, RAW_TIMELINE)

    fun settingsPage(page: SettingsPage) = "settings-${page.name.lowercase()}"

    fun spot(source: SpotSource) = "spot/${spotArgument(source)}"

    /** The vehicle at the park pin with [pinId]. */
    fun vehicle(pinId: Long) = "vehicle/$pinId"
}

/** [source] as one piece of a route; it holds all there is to know, so the details can be opened again after the app was closed. */
internal fun spotArgument(source: SpotSource): String = when (source) {
    is SpotSource.Pin -> "pin_${source.id}"
    is SpotSource.Mark -> "mark_${source.id}"
    is SpotSource.RideEnd -> "ride_${source.transport}_${source.timeMillis}_${source.place.latitude}_${source.place.longitude}"
}

/** The inverse of [spotArgument]. */
internal fun spotSourceOf(argument: String): SpotSource {
    val parts = argument.split("_")
    return when (parts[0]) {
        "pin" -> SpotSource.Pin(parts[1].toLong())
        "mark" -> SpotSource.Mark(parts[1].toLong())
        else -> SpotSource.RideEnd(Transport.valueOf(parts[1]), parts[2].toLong(), Place(parts[3].toDouble(), parts[4].toDouble()))
    }
}

/**
 * What to set so that the raw data are drawn and, when they are opened from a spot, reach back to [spotMillis]: the day of the spot
 * unless the time range in [settings] holds it already.
 */
internal fun rawDataSettings(settings: Settings, spotMillis: Long?, clock: Clock): Map<String, Any?> {
    val shown = mapOf(SettingKeys.MAP_SHOW_RAW_DATA.name to true)
    if (spotMillis == null) return shown
    val window = timeFilterOf(settings).window(clock)
    val isInside = spotMillis >= (window.fromMillis ?: Long.MIN_VALUE) && spotMillis < (window.toMillis ?: Long.MAX_VALUE)
    if (isInside) return shown
    val day = Instant.ofEpochMilli(spotMillis).atZone(clock.zone).toLocalDate()
    return shown + TimeFilter.Custom(day, day).toSettingValues()
}
