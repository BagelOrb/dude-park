package com.bagelorb.dudepark.feature.timeline

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A full-width rule with a date: the start of local day [date] at [timeMillis]. */
data class DayBoundary(val timeMillis: Long, val date: LocalDate)

/** A tick in the time gutter; [isHour] ticks are at a whole local hour and carry the label. */
data class Tick(val timeMillis: Long, val isHour: Boolean)

/**
 * The local midnights in `[fromMillis, toMillis)` in [zone]. Days follow the zone given now: the data is stored as instants, so a change of
 * zone just moves the rules. A day that is 23 or 25 hours long (DST) is what the zone's rules say, and a day whose midnight does not exist
 * starts when the clock jumps ([LocalDate.atStartOfDay]).
 */
fun dayBoundaries(fromMillis: Long, toMillis: Long, zone: ZoneId): List<DayBoundary> {
    val firstDay = Instant.ofEpochMilli(fromMillis).atZone(zone).toLocalDate()
    val lastDay = Instant.ofEpochMilli(toMillis).atZone(zone).toLocalDate()
    return generateSequence(firstDay) { it.plusDays(1) }.takeWhile { it <= lastDay }
        .map { DayBoundary(it.atStartOfDay(zone).toInstant().toEpochMilli(), it) }
        .filter { it.timeMillis in fromMillis until toMillis }
        .toList()
}

/**
 * The ticks every [stepMinutes] of local clock time in `[fromMillis, toMillis)`: those instants whose local minute of the day is a
 * multiple of the step, so a half-hour zone and a DST change keep ticks on the local hours (the hour that repeats in autumn gets two sets
 * of ticks). Candidates are on a grid that divides both the step and 15 minutes, the finest unit of any zone offset in use.
 */
fun ticks(fromMillis: Long, toMillis: Long, stepMinutes: Int, zone: ZoneId): List<Tick> {
    val gridMillis = gcd(stepMinutes, GRID_MINUTES) * MILLIS_PER_MINUTE
    val result = mutableListOf<Tick>()
    var time = -Math.floorDiv(-fromMillis, gridMillis) * gridMillis
    while (time < toMillis) {
        val minuteOfDay = Instant.ofEpochMilli(time).atZone(zone).toLocalTime().let { it.hour * 60 + it.minute }
        if (minuteOfDay % stepMinutes == 0) result += Tick(time, isHour = minuteOfDay % MINUTES_PER_HOUR == 0)
        time += gridMillis
    }
    return result
}

private val TICK_STEPS_MINUTES = listOf(1, 2, 5, 10, 15, 30, 60, 120, 180, 360, 720)

/** The smallest tick step in minutes whose ticks are at least [minGapPx] apart on a screen [heightPx] tall showing [spanMillis]. */
fun tickStepMinutes(spanMillis: Long, heightPx: Float, minGapPx: Float): Int =
    TICK_STEPS_MINUTES.firstOrNull { it * MILLIS_PER_MINUTE * heightPx / spanMillis >= minGapPx } ?: TICK_STEPS_MINUTES.last()

/**
 * How far apart the times in the gutter are, in minutes: under an hour when those are [minGapPx] apart, else every hour, or as many hours
 * as it takes to keep lines of text [linePx] high from touching.
 */
fun labelStepMinutes(spanMillis: Long, heightPx: Float, minGapPx: Float, linePx: Float): Int {
    val step = tickStepMinutes(spanMillis, heightPx, minGapPx)
    return if (step < MINUTES_PER_HOUR) step else maxOf(MINUTES_PER_HOUR, tickStepMinutes(spanMillis, heightPx, linePx))
}

private tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)

private const val GRID_MINUTES = 15
private const val MINUTES_PER_HOUR = 60
private const val MILLIS_PER_MINUTE = 60_000L
