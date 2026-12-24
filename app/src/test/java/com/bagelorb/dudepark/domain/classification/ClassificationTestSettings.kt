package com.bagelorb.dudepark.domain.classification

import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.classificationSettingsOf
import com.bagelorb.dudepark.core.testing.testSettingsSpec

/** The classification settings of the shipped defaults file. */
internal val testClassification: ClassificationSettings = classificationSettingsOf(Settings.defaults(testSettingsSpec))
