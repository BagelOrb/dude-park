package com.bagelorb.dudepark.core.settings

import com.bagelorb.dudepark.core.model.TimeFilter

/** The time filter the `map.*` settings describe; a custom range without both days falls back to the default range. */
fun timeFilterOf(settings: Settings): TimeFilter = presetOf(settings, settings[SettingKeys.MAP_TIME_RANGE])
    ?: presetOf(settings, settings.spec.def(SettingKeys.MAP_TIME_RANGE.name).default as String)
    ?: TimeFilter.Last24Hours

private fun presetOf(settings: Settings, name: String): TimeFilter? = when (name) {
    "today" -> TimeFilter.Today
    "last24h" -> TimeFilter.Last24Hours
    "last7d" -> TimeFilter.Last7Days
    "all" -> TimeFilter.All
    "custom" -> {
        val first = settings[SettingKeys.MAP_CUSTOM_FIRST_DAY]
        val last = settings[SettingKeys.MAP_CUSTOM_LAST_DAY]
        if (first != null && last != null) TimeFilter.Custom(first, last) else null
    }
    else -> null
}

/** The `map.*` values that choose this filter; a preset leaves the stored custom days alone. */
fun TimeFilter.toSettingValues(): Map<String, Any?> = when (this) {
    TimeFilter.Today -> mapOf(SettingKeys.MAP_TIME_RANGE.name to "today")
    TimeFilter.Last24Hours -> mapOf(SettingKeys.MAP_TIME_RANGE.name to "last24h")
    TimeFilter.Last7Days -> mapOf(SettingKeys.MAP_TIME_RANGE.name to "last7d")
    TimeFilter.All -> mapOf(SettingKeys.MAP_TIME_RANGE.name to "all")
    is TimeFilter.Custom -> mapOf(
        SettingKeys.MAP_TIME_RANGE.name to "custom",
        SettingKeys.MAP_CUSTOM_FIRST_DAY.name to first,
        SettingKeys.MAP_CUSTOM_LAST_DAY.name to last,
    )
}
