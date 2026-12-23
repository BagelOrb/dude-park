package com.bagelorb.dudepark.core.settings

/**
 * The name of the string resource with the [part] ("title" or "summary") of setting [key]: `detection.maxGapMinutes` →
 * `setting_detection_maxGapMinutes_title`.
 */
fun settingStringName(key: String, part: String): String = "setting_${key.replace('.', '_')}_$part"

/** The name of the string resource with the label of [option] of the enum setting [key]. */
fun settingOptionStringName(key: String, option: String): String = "setting_${key.replace('.', '_')}_option_$option"
