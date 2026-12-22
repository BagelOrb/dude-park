package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.detectionSettingsOf
import com.bagelorb.dudepark.domain.detection.DetectionSettings

/** The detection settings of the shipped defaults file: what the app uses until the user changes something. */
val testDetection: DetectionSettings = detectionSettingsOf(Settings.defaults(testSettingsSpec))
