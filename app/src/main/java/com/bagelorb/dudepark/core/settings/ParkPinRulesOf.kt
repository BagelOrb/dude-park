package com.bagelorb.dudepark.core.settings

import com.bagelorb.dudepark.domain.pins.ParkPinRules
import java.time.Duration

/** The rules of the park pins in [settings]: the `pins.*` ones, and the recording gaps as the detection sees them. */
fun parkPinRulesOf(settings: Settings): ParkPinRules {
    val walk = settings[SettingKeys.PINS_WALK_METERS_PER_MINUTE]
    // Nobody runs slower than they walk, whatever the two settings say.
    val run = maxOf(settings[SettingKeys.PINS_RUN_METERS_PER_MINUTE], walk)
    return ParkPinRules(
        minTripMeters = settings[SettingKeys.PINS_MIN_TRIP_METERS].toDouble(),
        nearMeters = settings[SettingKeys.PINS_NEAR_METERS].toDouble(),
        takeMeters = settings[SettingKeys.PINS_TAKE_METERS].toDouble(),
        onlyMove = settings[SettingKeys.PINS_ONLY_MOVE],
        minStop = Duration.ofMinutes(settings[SettingKeys.PINS_MIN_STOP_MINUTES].toLong()),
        maxGap = Duration.ofMinutes(settings[SettingKeys.MAX_GAP_MINUTES].toLong()),
        maxBridgeGap = Duration.ofMinutes(settings[SettingKeys.MAX_BRIDGE_GAP_MINUTES].toLong()),
        walkMetersPerMinute = walk.toDouble(),
        runMetersPerMinute = run.toDouble(),
        estimateLag = Duration.ofMinutes(settings[SettingKeys.PINS_ESTIMATE_LAG_MINUTES].toLong()),
        lateStartWalk = Duration.ofMinutes(settings[SettingKeys.PINS_LATE_START_WALK_MINUTES].toLong()),
    )
}
