package com.bagelorb.dudepark.core.settings

import com.bagelorb.dudepark.domain.pins.ParkPinRules
import java.time.Duration

/** The rules of the park pins in [settings]: the `pins.*` ones, and the recording gaps as the detection sees them. */
fun parkPinRulesOf(settings: Settings) = ParkPinRules(
    minTripMeters = settings[SettingKeys.PINS_MIN_TRIP_METERS].toDouble(),
    nearMeters = settings[SettingKeys.PINS_NEAR_METERS].toDouble(),
    minStop = Duration.ofMinutes(settings[SettingKeys.PINS_MIN_STOP_MINUTES].toLong()),
    maxGap = Duration.ofMinutes(settings[SettingKeys.MAX_GAP_MINUTES].toLong()),
    maxBridgeGap = Duration.ofMinutes(settings[SettingKeys.MAX_BRIDGE_GAP_MINUTES].toLong()),
    walkMetersPerMinute = settings[SettingKeys.PINS_WALK_METERS_PER_MINUTE].toDouble(),
    runMetersPerMinute = settings[SettingKeys.PINS_RUN_METERS_PER_MINUTE].toDouble(),
)
