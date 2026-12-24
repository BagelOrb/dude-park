package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.Loc
import java.time.Duration
import java.time.Instant
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Writes a log minute by minute, a loc and an estimate each, as tracking does. Positions are metres east and north of a fixed point.
 * The error of a loc is a few metres, the same in every run.
 */
class SimulatedLog(
    start: Instant = Instant.parse("2026-01-01T10:00:00Z"),
    /** Whether each loc carries the speed moved at. */
    private val recordsSpeeds: Boolean = false,
) {
    val locs = mutableListOf<Loc>()
    val estimates = mutableListOf<ActivityEstimate>()

    var now: Instant = start
        private set
    var east = 0.0
        private set
    var north = 0.0
        private set

    /** Standing still for [minutes]. */
    fun stay(minutes: Int, type: ActivityType? = ActivityType.STILL) = go(minutes, 0.0, 0.0, type)

    /** Moving [eastPerMinute] and [northPerMinute] metres for [minutes]; without a [type], no estimate comes in. */
    fun go(minutes: Int, eastPerMinute: Double, northPerMinute: Double = 0.0, type: ActivityType?) = apply {
        repeat(minutes) {
            now += Duration.ofMinutes(1)
            east += eastPerMinute
            north += northPerMinute
            locs += loc((hypot(eastPerMinute, northPerMinute) / 60).toFloat().takeIf { recordsSpeeds })
            if (type != null) estimates += ActivityEstimate(now, mapOf(type to 90))
        }
    }

    fun drive(minutes: Int, eastPerMinute: Double = 600.0) = go(minutes, eastPerMinute, type = ActivityType.IN_VEHICLE)

    fun cycle(minutes: Int, eastPerMinute: Double = 250.0) = go(minutes, eastPerMinute, type = ActivityType.ON_BICYCLE)

    fun walk(minutes: Int, northPerMinute: Double = 80.0) = go(minutes, 0.0, northPerMinute, ActivityType.WALKING)

    /** Nothing is recorded for [minutes], in which the phone moves [eastMeters]. */
    fun unrecorded(minutes: Int, eastMeters: Double = 0.0) = apply {
        now += Duration.ofMinutes(minutes.toLong())
        east += eastMeters
    }

    private fun loc(speed: Float?): Loc {
        val n = locs.size
        return Loc(
            latitude = latitudeOf(north + 4 * sin(2.4 * n)),
            longitude = longitudeOf(east + 4 * cos(1.7 * n)),
            accuracyMeters = 8f,
            altitudeMeters = null,
            speedMetersPerSecond = speed,
            bearingDegrees = null,
            time = now,
            provider = "fused",
            extra = null,
        )
    }

    companion object {
        private const val METERS_PER_DEGREE = 111_195.0
        private const val LATITUDE = 52.0

        fun latitudeOf(north: Double) = LATITUDE + north / METERS_PER_DEGREE

        fun longitudeOf(east: Double) = 5.0 + east / (METERS_PER_DEGREE * cos(Math.toRadians(LATITUDE)))
    }
}
