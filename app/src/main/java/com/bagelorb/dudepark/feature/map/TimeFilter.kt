package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.TimeWindow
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
