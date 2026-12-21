package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.Settings
import java.time.Clock
import java.time.Duration
import java.time.LocalDate

/** Which part of the location log the map shows. */
sealed interface TimeFilter {
    /** The window this choice means at the clock's current time, in the clock's zone. */
    fun window(clock: Clock): TimeWindow

    /** From local midnight on. */
    data object Today : TimeFilter {
        override fun window(clock: Clock) = TimeWindow(clock.startOfDay(LocalDate.now(clock)), null)
    }

    /** From 24 hours ago on. */
    data object Last24Hours : TimeFilter {
        override fun window(clock: Clock) = TimeWindow(clock.instant().minus(Duration.ofHours(24)).toEpochMilli(), null)
    }

    /** Seven calendar days including today: from the start of the day six days ago. */
    data object Last7Days : TimeFilter {
        override fun window(clock: Clock) = TimeWindow(clock.startOfDay(LocalDate.now(clock).minusDays(6)), null)
    }

    data object All : TimeFilter {
        override fun window(clock: Clock) = TimeWindow(null, null)
    }

    /** The whole local days [first] to [last], both included. */
    data class Custom(val first: LocalDate, val last: LocalDate) : TimeFilter {
        init {
            require(first <= last) { "first ($first) is after last ($last)" }
        }

        override fun window(clock: Clock) = TimeWindow(clock.startOfDay(first), clock.startOfDay(last.plusDays(1)))
    }
}

private fun Clock.startOfDay(day: LocalDate): Long = day.atStartOfDay(zone).toInstant().toEpochMilli()

/** The time filter the `map.*` settings describe; a custom range without both days falls back to the default range. */
fun timeFilterOf(settings: Settings): TimeFilter = presetOf(settings, settings.string(SettingKeys.MAP_TIME_RANGE))
    ?: presetOf(settings, settings.spec.def(SettingKeys.MAP_TIME_RANGE).default as String)
    ?: TimeFilter.Last24Hours

private fun presetOf(settings: Settings, name: String): TimeFilter? = when (name) {
    "today" -> TimeFilter.Today
    "last24h" -> TimeFilter.Last24Hours
    "last7d" -> TimeFilter.Last7Days
    "all" -> TimeFilter.All
    "custom" -> {
        val first = settings.date(SettingKeys.MAP_CUSTOM_FIRST_DAY)
        val last = settings.date(SettingKeys.MAP_CUSTOM_LAST_DAY)
        if (first != null && last != null) TimeFilter.Custom(first, last) else null
    }
    else -> null
}

/** The `map.*` values that choose this filter; a preset leaves the stored custom days alone. */
fun TimeFilter.toSettingValues(): Map<String, Any?> = when (this) {
    TimeFilter.Today -> mapOf(SettingKeys.MAP_TIME_RANGE to "today")
    TimeFilter.Last24Hours -> mapOf(SettingKeys.MAP_TIME_RANGE to "last24h")
    TimeFilter.Last7Days -> mapOf(SettingKeys.MAP_TIME_RANGE to "last7d")
    TimeFilter.All -> mapOf(SettingKeys.MAP_TIME_RANGE to "all")
    is TimeFilter.Custom -> mapOf(
        SettingKeys.MAP_TIME_RANGE to "custom",
        SettingKeys.MAP_CUSTOM_FIRST_DAY to first,
        SettingKeys.MAP_CUSTOM_LAST_DAY to last,
    )
}
