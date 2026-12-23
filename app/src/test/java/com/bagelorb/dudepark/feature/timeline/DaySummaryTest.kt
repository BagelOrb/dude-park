package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.domain.detection.DetectedSpan
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.detection.distanceMeters
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class DaySummaryTest {
    private val zone = ZoneId.of("Europe/Amsterdam")

    /** Spring forward: 29 March 2026 has 23 hours in Amsterdam. */
    private val day = LocalDate.of(2026, 3, 29)
    private val hour = 3_600_000L
    private val maxGap = Duration.ofMinutes(5)

    private fun at(day: Int, hourOfDay: Int, minute: Int = 0): Instant = LocalDateTime.of(2026, 3, day, hourOfDay, minute).atZone(zone).toInstant()

    private fun ms(day: Int, hourOfDay: Int, minute: Int = 0) = at(day, hourOfDay, minute).toEpochMilli()

    private fun single(time: Instant, latitude: Double) = TrackPoint.Single(aLoc(time = time).copy(latitude = latitude, longitude = 5.0))

    @Test
    fun aLoneLocInsideAStopAddsOnlyTheWayOutOfTheStop() {
        val stop = TrackPoint.Stationary(52.0, 5.0, at(29, 10), at(29, 10, 20), 3, 10f)
        val points = listOf(stop, single(at(29, 10, 10), 52.01), single(at(29, 10, 22), 52.001))

        val summary = daySummary(day, zone, points, emptyList(), emptyList(), maxGap)

        assertEquals(distanceMeters(52.0, 5.0, 52.001, 5.0), summary.distanceMeters, 1e-6)
    }

    @Test
    fun aLoneLocAtTheSameTimeAsTheEndOfAStopAddsNoDistance() {
        val stop = TrackPoint.Stationary(52.0, 5.0, at(29, 10), at(29, 10, 20), 3, 10f)
        val points = listOf(stop, single(at(29, 10, 20), 52.01), single(at(29, 10, 22), 52.001))

        val summary = daySummary(day, zone, points, emptyList(), emptyList(), maxGap)

        assertEquals(distanceMeters(52.0, 5.0, 52.001, 5.0), summary.distanceMeters, 1e-6)
    }

    @Test
    fun aDayThatLosesAnHourHas23Hours() {
        val spans = listOf(DetectedSpan(ms(28, 23), ms(30, 1), ActivityClass.STILL))

        val summary = daySummary(day, zone, emptyList(), spans, emptyList(), maxGap)

        assertEquals(23 * hour, summary.detected[ActivityClass.STILL])
    }

    @Test
    fun detectedAndLabelledTimeIsClippedToTheDayPerClass() {
        val spans = listOf(
            DetectedSpan(ms(28, 23), ms(29, 1), ActivityClass.VEHICLE),
            DetectedSpan(ms(29, 12), ms(29, 14), ActivityClass.VEHICLE),
            DetectedSpan(ms(29, 14), ms(29, 15), ActivityClass.UNKNOWN),
        )
        val labels = listOf(Label(1, ms(29, 22), ms(30, 2), LabelClass.BICYCLE, null, 0, 0))

        val summary = daySummary(day, zone, emptyList(), spans, labels, maxGap)

        assertEquals(mapOf(ActivityClass.VEHICLE to 3 * hour, ActivityClass.UNKNOWN to hour), summary.detected)
        assertEquals(mapOf(LabelClass.BICYCLE to 2 * hour), summary.labelled)
    }

    @Test
    fun distanceIsTheLinePiecesOfTheDayWithoutThoseAcrossAGapAndStopsAreCounted() {
        val points = listOf(
            single(at(28, 12), 50.0),
            single(at(29, 10), 52.0),
            single(at(29, 10, 1), 52.001),
            TrackPoint.Stationary(52.002, 5.0, at(29, 10, 2), at(29, 11), 5, 10f),
            single(at(29, 11, 1), 52.003),
            // Across a recording gap: no distance.
            single(at(29, 13), 52.5),
        )

        val summary = daySummary(day, zone, points, emptyList(), emptyList(), maxGap)

        val expected = distanceMeters(52.0, 5.0, 52.001, 5.0) + distanceMeters(52.001, 5.0, 52.002, 5.0) + distanceMeters(52.002, 5.0, 52.003, 5.0)
        assertEquals(expected, summary.distanceMeters, 0.01)
        assertEquals(1, summary.stops)
    }

    @Test
    fun theHeaderDayIsThatOfTheTopEdgeAndMidnightBelongsToTheDayBefore() {
        assertEquals(day, headerDay(ms(29, 12), zone))
        assertEquals(LocalDate.of(2026, 3, 28), headerDay(ms(29, 0), zone))
    }

    @Test
    fun theViewForADayHasItsEndAtTheTop() {
        assertEquals(ms(30, 0), topForDay(day, zone))
        assertEquals(day, headerDay(topForDay(day, zone), zone))
    }

    @Test
    fun labelledTimeIsCutToTheTimeRange() {
        val labels = listOf(Label(1, ms(29, 8), ms(29, 12), LabelClass.STILL, null, 0, 0))

        val summary = daySummary(day, zone, emptyList(), emptyList(), labels, maxGap, TimeWindow(ms(29, 11), null))

        assertEquals(mapOf(LabelClass.STILL to hour), summary.labelled)
    }

    @Test
    fun aStepBelongsToTheDayItStartsOn() {
        val points = listOf(single(at(28, 23, 59), 52.0), single(at(29, 0, 1), 52.001), single(at(29, 23, 59), 52.1), single(at(30, 0, 1), 52.102))

        val summary = daySummary(day, zone, points, emptyList(), emptyList(), maxGap)

        assertEquals(distanceMeters(52.1, 5.0, 52.102, 5.0), summary.distanceMeters, 1e-6)
    }

    @Test
    fun aStepLeavingAtMidnightBelongsToTheDayThatStarts() {
        val points = listOf(single(at(29, 0), 52.0), single(at(29, 0, 1), 52.001), single(at(30, 0), 52.1), single(at(30, 0, 1), 52.102))

        val summary = daySummary(day, zone, points, emptyList(), emptyList(), maxGap)

        assertEquals(distanceMeters(52.0, 5.0, 52.001, 5.0), summary.distanceMeters, 1e-6)
    }

    @Test
    fun theWayIntoAStopThatStartsAsTheLastLocWasTakenCounts() {
        val stop = TrackPoint.Stationary(52.001, 5.0, at(29, 10), at(29, 10, 20), 3, 10f)

        val summary = daySummary(day, zone, listOf(single(at(29, 10), 52.0), stop), emptyList(), emptyList(), maxGap)

        assertEquals(distanceMeters(52.0, 5.0, 52.001, 5.0), summary.distanceMeters, 1e-6)
    }

    @Test
    fun aStepOfExactlyTheMaximumGapCounts() {
        val points = listOf(single(at(29, 10), 52.0), single(at(29, 10, 5), 52.001))

        val summary = daySummary(day, zone, points, emptyList(), emptyList(), maxGap)

        assertEquals(distanceMeters(52.0, 5.0, 52.001, 5.0), summary.distanceMeters, 1e-6)
    }

    @Test
    fun classesWithoutTimeInTheDayAreLeftOut() {
        val spans = listOf(DetectedSpan(ms(28, 22), ms(29, 0), ActivityClass.STILL))
        val labels = listOf(Label(1, ms(29, 10), ms(29, 12), LabelClass.STILL, null, 0, 0))

        val summary = daySummary(day, zone, emptyList(), spans, labels, maxGap, TimeWindow(null, ms(29, 10)))

        assertEquals(emptyMap<ActivityClass, Long>() to emptyMap<LabelClass, Long>(), summary.detected to summary.labelled)
    }

    @Test
    fun onlyStopsThatOverlapTheDayAreCounted() {
        fun stop(from: Instant, to: Instant) = TrackPoint.Stationary(52.0, 5.0, from, to, 3, 10f)
        val points = listOf(
            stop(at(28, 20), at(29, 0)),
            stop(at(28, 23), at(29, 0, 1)),
            stop(at(29, 23, 59), at(30, 1)),
            stop(at(30, 0), at(30, 2)),
        )

        val summary = daySummary(day, zone, points, emptyList(), emptyList(), maxGap)

        assertEquals(2, summary.stops)
    }
}
