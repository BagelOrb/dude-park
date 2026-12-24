package com.bagelorb.dudepark.domain.classification

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.testing.testDetection
import com.bagelorb.dudepark.domain.detection.detectTrack
import java.time.Instant
import java.util.Random
import java.util.SplittableRandom
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max

/*
 * The made-up journeys of docs/specs/activity-classification.md: legs of one class at one speed going east, a loc every so often with
 * GPS noise on its position and speed, and Google's estimates once a minute. This is the only place noise is made.
 */

/** [minutes] of [activityClass] at about [kmh] (0: standing). */
internal data class Leg(val activityClass: ActivityClass, val minutes: Int, val kmh: Double)

/** What Google says [minute] minutes into the journey, while the truth is [truth]. */
internal fun interface EstimateModel {
    fun confidences(truth: ActivityClass, minute: Int, random: Random): Map<ActivityType, Int>
}

private val TYPES = mapOf(
    ActivityClass.STILL to ActivityType.STILL,
    ActivityClass.ON_FOOT to ActivityType.ON_FOOT,
    ActivityClass.BICYCLE to ActivityType.ON_BICYCLE,
    ActivityClass.VEHICLE to ActivityType.IN_VEHICLE,
)

/** Google is right: [sure] for the class of the moment and [doubt] for each other one. */
internal fun confidencesFor(activityClass: ActivityClass, sure: Int = 75, doubt: Int = 5): Map<ActivityType, Int> =
    TYPES.entries.associate { (key, type) -> type to if (key == activityClass) sure else doubt }

internal val honestEstimates = EstimateModel { truth, _, _ -> confidencesFor(truth) }

/** What Google often reports when it has no idea: the same for every type. */
internal val CLUELESS: Map<ActivityType, Int> =
    ActivityType.entries.filter { it != ActivityType.TILTING }.associateWith { if (it == ActivityType.UNKNOWN) 40 else 10 }

internal class Journey(
    val legs: List<Leg>,
    val secondsPerLoc: Int = 60,
    val accuracy: Double = 15.0,
    val hasSpeeds: Boolean = true,
    val estimates: EstimateModel? = null,
    /** When the journey starts, in minutes, and how far east of the fixed point. */
    val startMinute: Int = 0,
    val startMeters: Double = 0.0,
)

internal class SimulatedJourney(val locs: List<Loc>, val estimates: List<ActivityEstimate>) {
    /** The classification of the track that detection makes of this log, with the shipped settings. */
    fun classify(): Classification =
        classifyActivity(detectTrack(locs, estimates, testDetection), estimates, testClassification)

    operator fun plus(other: SimulatedJourney) = SimulatedJourney(locs + other.locs, estimates + other.estimates)
}

internal val JOURNEY_START: Instant = Instant.parse("2026-03-01T08:00:00Z")

internal fun atMinute(minute: Double): Instant = JOURNEY_START.plusMillis((minute * 60_000).toLong())

private const val METERS_PER_DEGREE = 111_195.0
private const val LATITUDE = 52.0

/** Successive small seeds give [Random] nearly the same first numbers, so they are spread first. */
private fun seeded(seed: Int) = Random(SplittableRandom(seed.toLong()).nextLong())

internal fun Journey.simulate(seed: Int): SimulatedJourney {
    val random = seeded(seed)
    val sigma = accuracy / 1.510
    val total = legs.sumOf { it.minutes } * 60
    fun legAt(second: Int): Leg {
        var end = 0
        return legs.firstOrNull { leg ->
            end += leg.minutes * 60
            second < end
        } ?: legs.last()
    }

    var east = startMeters
    val locs = (0..total step secondsPerLoc).map { second ->
        val leg = legAt(second)
        val speed = max(0.0, leg.kmh * (1 + 0.15 * random.nextGaussian()))
        val reported = if (leg.kmh > 0) max(0.0, speed + 0.8 * random.nextGaussian()) else abs(0.5 * random.nextGaussian())
        val loc = Loc(
            latitude = LATITUDE + sigma * random.nextGaussian() / METERS_PER_DEGREE,
            longitude = 5.0 + (east + sigma * random.nextGaussian()) / (METERS_PER_DEGREE * cos(Math.toRadians(LATITUDE))),
            accuracyMeters = accuracy.toFloat(),
            altitudeMeters = null,
            speedMetersPerSecond = (reported / 3.6).toFloat().takeIf { hasSpeeds },
            bearingDegrees = null,
            time = atMinute(startMinute + second / 60.0),
            provider = "gps",
            extra = null,
        )
        east += speed / 3.6 * secondsPerLoc
        loc
    }
    val said = estimates?.let { model ->
        (0..total / 60).map { ActivityEstimate(atMinute((startMinute + it).toDouble()), model.confidences(legAt(it * 60).activityClass, it, random)) }
    }.orEmpty()
    return SimulatedJourney(locs, said)
}
