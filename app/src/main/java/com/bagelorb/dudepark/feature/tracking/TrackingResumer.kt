package com.bagelorb.dudepark.feature.tracking

import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsRepository

/** Brings tracking back after something that Android doesn't recreate the [TrackingService] after: a reboot or an update of the app. */
class TrackingResumer(
    private val switch: TrackingSwitch,
    private val trackingState: TrackingState,
    private val controller: TrackingController,
    private val settings: SettingsRepository,
) {
    /** Resumes if tracking was on and the setting allows it. If it doesn't, tracking is off from now on, as the user chose. */
    fun onRestarted() {
        if (!switch.isOn || trackingState.isTracking.value) return
        when {
            settings.settings.value[SettingKeys.RESUME_AFTER_RESTART] -> controller.resume()
            !switch.isSaidNow -> switch.isOn = false // otherwise the user has just started tracking, which may not run yet
        }
    }
}
