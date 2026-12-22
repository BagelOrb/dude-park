package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.ParkPin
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
)

fun shownOverlaysOf(settings: Settings, pins: List<ParkPin>): ShownOverlays {
    val parkPins = settings[SettingKeys.MAP_SHOW_PARK_PINS]
    return ShownOverlays(settings[SettingKeys.MAP_SHOW_RAW_DATA], parkPins, if (parkPins) pins else emptyList(), pinLooksOf(settings))
}

fun pinLooksOf(settings: Settings): Map<Transport, PinLook> = mapOf(
    Transport.VEHICLE to PinLook(
        PinIcon.of(settings[SettingKeys.PINS_VEHICLE_ICON]), PinColor.of(settings[SettingKeys.PINS_VEHICLE_COLOR]),
    ),
    Transport.BICYCLE to PinLook(
        PinIcon.of(settings[SettingKeys.PINS_BICYCLE_ICON]), PinColor.of(settings[SettingKeys.PINS_BICYCLE_COLOR]),
    ),
)
