package com.bagelorb.dudepark.core.model

import com.bagelorb.dudepark.core.testing.TestKind
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.experimental.categories.Category

/** [TimeFilter.window] with a fixed clock and zone. */
@Category(TestKind.Logic::class)
class TimeFilterTest {
    private fun clock(instant: String, zone: String = "UTC") = Clock.fixed(Instant.parse(instant), ZoneId.of(zone))

    private fun millis(instant: String) = Instant.parse(instant).toEpochMilli()

    @Test
    fun todayStartsAtLocalMidnightWithAnOpenEnd() {
        val window = TimeFilter.Today.window(clock("2026-03-10T15:30:00Z"))

        assertEquals(TimeWindow(millis("2026-03-10T00:00:00Z"), null), window)
    }

    @Test
    fun todayUsesTheDeviceZoneForMidnight() {
        // 2026-03-10 23:30 UTC is already 00:30 on the 11th in Amsterdam (UTC+1).
        val window = TimeFilter.Today.window(clock("2026-03-10T23:30:00Z", "Europe/Amsterdam"))

        assertEquals(TimeWindow(millis("2026-03-10T23:00:00Z"), null), window)
    }

    @Test
    fun last24HoursStartsExactly24HoursAgo() {
        val window = TimeFilter.Last24Hours.window(clock("2026-03-10T15:30:00Z"))

        assertEquals(TimeWindow(millis("2026-03-09T15:30:00Z"), null), window)
    }

    @Test
    fun last7DaysStartsAtMidnightSixDaysAgo() {
        val window = TimeFilter.Last7Days.window(clock("2026-03-10T15:30:00Z"))

        assertEquals(TimeWindow(millis("2026-03-04T00:00:00Z"), null), window)
    }

    @Test
    fun allHasNoBounds() {
        assertEquals(TimeWindow(null, null), TimeFilter.All.window(clock("2026-03-10T15:30:00Z")))
    }

    @Test
    fun todayAcrossTheSpringForwardChangeStartsAtLocalMidnight() {
        // Amsterdam, 2026-03-29: clocks go 02:00 → 03:00; the day is 23 h long. Midnight is still 00:00 CET = 23:00Z on the 28th.
        val window = TimeFilter.Today.window(clock("2026-03-29T10:00:00Z", "Europe/Amsterdam"))

        assertEquals(TimeWindow(millis("2026-03-28T23:00:00Z"), null), window)
    }

    @Test
    fun last7DaysAcrossTheSpringForwardChangeIsNotNMultiplesOf24Hours() {
        // 2026-03-26 00:00 CET = 2026-03-25T23:00Z; the window contains the 23 h day, so it is not now − n × 24 h.
        val window = TimeFilter.Last7Days.window(clock("2026-04-01T10:00:00Z", "Europe/Amsterdam"))

        assertEquals(TimeWindow(millis("2026-03-25T23:00:00Z"), null), window)
    }

    @Test
    fun last7DaysAcrossTheFallBackChangeStartsAtLocalMidnight() {
        // Amsterdam, 2026-10-25: clocks go 03:00 → 02:00. Start: 2026-10-22 00:00 CEST = 2026-10-21T22:00Z.
        val window = TimeFilter.Last7Days.window(clock("2026-10-28T10:00:00Z", "Europe/Amsterdam"))

        assertEquals(TimeWindow(millis("2026-10-21T22:00:00Z"), null), window)
    }

    @Test
    fun customOneDayCoversThatWholeDay() {
        val day = LocalDate.of(2026, 3, 10)
        val window = TimeFilter.Custom(day, day).window(clock("2026-03-12T08:00:00Z"))

        assertEquals(TimeWindow(millis("2026-03-10T00:00:00Z"), millis("2026-03-11T00:00:00Z")), window)
    }

    @Test
    fun customSeveralDaysEndsAtTheStartOfTheDayAfterTheLast() {
        val window = TimeFilter.Custom(LocalDate.of(2026, 3, 3), LocalDate.of(2026, 3, 5)).window(clock("2026-03-12T08:00:00Z"))

        assertEquals(TimeWindow(millis("2026-03-03T00:00:00Z"), millis("2026-03-06T00:00:00Z")), window)
    }

    @Test
    fun customAcrossTheDstChangeUsesLocalMidnights() {
        val day = LocalDate.of(2026, 3, 29)
        val window = TimeFilter.Custom(day, day).window(clock("2026-04-01T08:00:00Z", "Europe/Amsterdam"))

        // 23 hours long.
        assertEquals(TimeWindow(millis("2026-03-28T23:00:00Z"), millis("2026-03-29T22:00:00Z")), window)
    }

    @Test
    fun customRejectsAFirstDayAfterTheLastDay() {
        assertThrows(IllegalArgumentException::class.java) {
            TimeFilter.Custom(LocalDate.of(2026, 3, 5), LocalDate.of(2026, 3, 4))
        }
    }
}
