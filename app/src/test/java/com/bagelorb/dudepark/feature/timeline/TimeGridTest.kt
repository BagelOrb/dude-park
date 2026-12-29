package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.testing.TestKind
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

/** The time gutter: where the date rules and the ticks go, in the device's zone, across DST changes. */
@Category(TestKind.Logic::class)
class TimeGridTest {
    private fun millis(instant: String) = Instant.parse(instant).toEpochMilli()

    private fun days(from: String, to: String, zone: String) = dayBoundaries(millis(from), millis(to), ZoneId.of(zone))

    @Test
    fun aDayBoundaryIsAtEachLocalMidnightInsideTheSpan() {
        val boundaries = days("2026-03-10T12:00:00Z", "2026-03-12T12:00:00Z", "UTC")

        assertEquals(listOf(millis("2026-03-11T00:00:00Z"), millis("2026-03-12T00:00:00Z")), boundaries.map { it.timeMillis })
        assertEquals(listOf(LocalDate.parse("2026-03-11"), LocalDate.parse("2026-03-12")), boundaries.map { it.date })
    }

    @Test
    fun theSpringForwardDayIsTwentyThreeHoursLong() {
        val boundaries = days("2026-03-27T12:00:00Z", "2026-03-30T12:00:00Z", "Europe/Amsterdam")

        assertEquals(
            listOf(millis("2026-03-27T23:00:00Z"), millis("2026-03-28T23:00:00Z"), millis("2026-03-29T22:00:00Z")),
            boundaries.map { it.timeMillis },
        )
    }

    @Test
    fun theFallBackDayIsTwentyFiveHoursLong() {
        val boundaries = days("2026-10-24T12:00:00Z", "2026-10-27T12:00:00Z", "Europe/Amsterdam")

        assertEquals(
            listOf(millis("2026-10-24T22:00:00Z"), millis("2026-10-25T23:00:00Z"), millis("2026-10-26T23:00:00Z")),
            boundaries.map { it.timeMillis },
        )
    }

    @Test
    fun aDayWhoseMidnightDoesNotExistStartsWhenTheClockJumps() {
        val boundaries = days("2026-03-07T12:00:00Z", "2026-03-08T12:00:00Z", "America/Havana")

        assertEquals(listOf(millis("2026-03-08T05:00:00Z")), boundaries.map { it.timeMillis })
        assertEquals(listOf(LocalDate.parse("2026-03-08")), boundaries.map { it.date })
    }

    @Test
    fun whenTheZoneChangesTheSameSpanGetsTheNewZonesMidnights() {
        val inUtc = days("2026-03-10T12:00:00Z", "2026-03-11T12:00:00Z", "UTC")
        val inIndia = days("2026-03-10T12:00:00Z", "2026-03-11T12:00:00Z", "Asia/Kolkata")

        assertEquals(listOf(millis("2026-03-11T00:00:00Z")), inUtc.map { it.timeMillis })
        assertEquals(listOf(millis("2026-03-10T18:30:00Z")), inIndia.map { it.timeMillis })
        assertEquals(LocalDate.parse("2026-03-11"), inIndia.single().date)
    }

    @Test
    fun aMidnightExactlyAtTheStartIsIncludedAndOneAtTheEndIsNot() {
        val boundaries = days("2026-03-10T00:00:00Z", "2026-03-11T00:00:00Z", "UTC")

        assertEquals(listOf(millis("2026-03-10T00:00:00Z")), boundaries.map { it.timeMillis })
    }

    private fun ticks(from: String, to: String, step: Int, zone: String = "UTC") =
        ticks(millis(from), millis(to), step, ZoneId.of(zone)).map { Instant.ofEpochMilli(it.timeMillis).toString() to it.isHour }

    @Test
    fun hourTicksAreAtWholeLocalHours() {
        assertEquals(
            listOf("2026-03-10T11:00:00Z" to true, "2026-03-10T12:00:00Z" to true),
            ticks("2026-03-10T10:30:00Z", "2026-03-10T12:30:00Z", 60),
        )
    }

    @Test
    fun minuteTicksBetweenTheHoursAreNotHourTicks() {
        assertEquals(
            listOf("2026-03-10T10:00:00Z" to true, "2026-03-10T10:15:00Z" to false, "2026-03-10T10:30:00Z" to false, "2026-03-10T10:45:00Z" to false),
            ticks("2026-03-10T10:00:00Z", "2026-03-10T11:00:00Z", 15),
        )
    }

    @Test
    fun theFirstTickIsTheFirstGridTimeAtOrAfterAnOffGridStart() {
        assertEquals(
            listOf("2026-03-10T10:15:00Z" to false, "2026-03-10T10:30:00Z" to false),
            ticks("2026-03-10T10:07:00Z", "2026-03-10T10:31:00Z", 15),
        )
    }

    @Test
    fun anOffGridStartBefore1970RoundsUpNotDown() {
        assertEquals(
            listOf("1970-01-01T00:00:00Z" to true, "1970-01-01T00:15:00Z" to false),
            ticks("1969-12-31T23:52:00Z", "1970-01-01T00:20:00Z", 15),
        )
    }

    @Test
    fun ticksFollowTheLocalClockInAHalfHourZone() {
        assertEquals(
            listOf("2026-03-10T10:30:00Z" to true, "2026-03-10T11:30:00Z" to true),
            ticks("2026-03-10T10:00:00Z", "2026-03-10T12:00:00Z", 60, "Asia/Kolkata"),
        )
    }

    @Test
    fun everyTwoHoursTicksStayOnEvenLocalHoursAfterTheClocksChange() {
        // Amsterdam jumps from 02:00 to 03:00 on 2026-03-29: local hours 00, 02 (gone), 04 …
        assertEquals(
            listOf("2026-03-28T23:00:00Z" to true, "2026-03-29T02:00:00Z" to true),
            ticks("2026-03-28T23:00:00Z", "2026-03-29T03:00:00Z", 120, "Europe/Amsterdam"),
        )
    }

    @Test
    fun theRepeatedHourOfTheFallBackGetsTwoTicks() {
        assertEquals(
            listOf("2026-10-25T00:00:00Z" to true, "2026-10-25T01:00:00Z" to true),
            ticks("2026-10-25T00:00:00Z", "2026-10-25T02:00:00Z", 60, "Europe/Amsterdam"),
        )
    }

    @Test
    fun theTickStepIsTheFinestOneWhoseTicksAreFarEnoughApart() {
        val hour = 3_600_000L
        assertEquals(10, tickStepMinutes(2 * hour, 720f, 48f))
        assertEquals(120, tickStepMinutes(24 * hour, 720f, 48f))
        assertEquals(1, tickStepMinutes(10 * 60_000L, 720f, 48f))
    }

    @Test
    fun everyHourHasItsTimeWhileTheLinesOfTextDontTouch() {
        val hour = 3_600_000L
        // 24 hours on 480 px are 20 px each, on 240 px 10 px: too little for a line of 14 px.
        assertEquals(60, labelStepMinutes(24 * hour, 480f, minGapPx = 40f, linePx = 14f))
        assertEquals(120, labelStepMinutes(24 * hour, 240f, minGapPx = 40f, linePx = 14f))
    }

    @Test
    fun zoomedInThereAreTimesBetweenTheHours() {
        assertEquals(10, labelStepMinutes(2 * 3_600_000L, 480f, minGapPx = 40f, linePx = 14f))
    }
}
