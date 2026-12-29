package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.ui.PinColor
import com.bagelorb.dudepark.core.ui.PinIcon
import com.bagelorb.dudepark.core.ui.PinLook

/** The two overlays of the map, each on or off by its own setting. Apart from [MapUiState], as neither waits for the track. */
data class ShownOverlays(
    /** The recorded data and all that follows from it; `MapLayers` choose within it. */
    val rawData: Boolean,
    val parkPins: Boolean,
    /** The pins to draw: none while [parkPins] is off. */
    val pins: List<ParkPin>,
    val looks: Map<Transport, PinLook>,
    /** The circle of a pin or parking mark whose accuracy is not known. */
    val unknownAccuracyMeters: Float,
)

fun shownOverlaysOf(settings: Settings, pins: List<ParkPin>): ShownOverlays {
    val parkPins = settings[SettingKeys.MAP_SHOW_PARK_PINS]
    return ShownOverlays(
        settings[SettingKeys.MAP_SHOW_RAW_DATA], parkPins, if (parkPins) pins else emptyList(), pinLooksOf(settings),
        settings[SettingKeys.PINS_HAND_ACCURACY_METERS].toFloat(),
    )
}

/** The layers to draw: none without the raw data, whatever is chosen within it. */
fun shownLayers(layers: MapLayers, rawData: Boolean): MapLayers = if (rawData) layers else MapLayers(shown = emptySet())

/** The mark of the parking card, which goes with the raw data. */
fun shownMark(state: MapUiState, overlays: ShownOverlays, tapped: TappedMark?): ParkingMark? =
    if (overlays.rawData) shownMark(state.parkingMarks, tapped, state.window?.log) else null

/** The pin of the pin card: the [tapped] one, as long as it is on the map. */
fun shownPin(overlays: ShownOverlays, tapped: Long?): ParkPin? = overlays.pins.firstOrNull { it.id == tapped }

fun pinLooksOf(settings: Settings): Map<Transport, PinLook> = mapOf(
    Transport.VEHICLE to PinLook(
        PinIcon.of(settings[SettingKeys.PINS_VEHICLE_ICON]), PinColor.of(settings[SettingKeys.PINS_VEHICLE_COLOR]),
    ),
    Transport.BICYCLE to PinLook(
        PinIcon.of(settings[SettingKeys.PINS_BICYCLE_ICON]), PinColor.of(settings[SettingKeys.PINS_BICYCLE_COLOR]),
    ),
)
