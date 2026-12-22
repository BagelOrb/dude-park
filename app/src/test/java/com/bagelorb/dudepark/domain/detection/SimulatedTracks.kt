package com.bagelorb.dudepark.domain.detection

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The simulated cases of docs/specs/track-segmentation.md, as `scripts/segmentation/sim.py` and `day.py` generate them (1 loc/min, noise per
 * axis with σ = accuracy / 1.510). The random numbers are Java's, so the measured rates differ a little from the Python ones.
 */
internal class SimulatedBlock(val east: DoubleArray, val north: DoubleArray, val minutes: DoubleArray, val sigma: DoubleArray) {
    fun fit(priors: SegmentationPriors = defaultPriors): List<SegmentRun> = fitBlock(east, north, minutes, sigma, priors).segments
}

internal val defaultPriors = SegmentationPriors(walkingSpeedMetersPerMinute = 80.0, positionReachMinutes = 30.0, minStopLocs = 5)

internal const val STROLL = 40.0
internal const val NORMAL = 80.0

/** The σ per axis of a loc with this accuracy, as the reference computes it. */
internal fun sigmaOf(accuracy: Double) = accuracy / 1.510

private class Track(val count: Int) {
    val east = DoubleArray(count)
    val north = DoubleArray(count)
    fun block(sigma: DoubleArray) = SimulatedBlock(east, north, DoubleArray(count) { it.toDouble() }, sigma)
}

/**
 * A generator for a case that draws its shape first. [Random] with successive small seeds starts with nearly the same number (its first
 * `nextDouble` is about 0.73 for every seed below a few hundred), which would give every walk the same duration.
 */
private fun seeded(seed: Int) = Random(java.util.SplittableRandom(seed.toLong()).nextLong())

/** AR(1) noise per axis with correlation [r] between successive locs. */
private fun Random.noise(count: Int, sigma: Double, r: Double): Array<DoubleArray> {
    val e = Array(count) { DoubleArray(2) }
    for (axis in 0..1) e[0][axis] = nextGaussian() * sigma
    for (i in 1 until count) for (axis in 0..1) e[i][axis] = r * e[i - 1][axis] + sqrt(1 - r * r) * sigma * nextGaussian()
    return e
}

private fun noisy(random: Random, eastTruth: DoubleArray, sigma: Double, r: Double): SimulatedBlock {
    val count = eastTruth.size
    val noise = random.noise(count, sigma, r)
    val track = Track(count)
    for (i in 0 until count) {
        track.east[i] = eastTruth[i] + noise[i][0]
        track.north[i] = noise[i][1]
    }
    return track.block(DoubleArray(count) { sigma })
}

/** A still phone at ±15 m. */
internal fun stillPhone(seed: Int, count: Int, r: Double) = noisy(Random(seed.toLong()), DoubleArray(count) { 100.0 }, sigmaOf(15.0), r)

/** Case (a): a straight walk at ±40 m, independent noise. */
internal fun straightWalk(seed: Int, speed: Double, count: Int = 20) =
    noisy(Random(seed.toLong()), DoubleArray(count) { speed * it }, sigmaOf(40.0), 0.0)

/** Cases (b) and (d): 30 locs still, the walk, 30 locs still, at ±15 m. */
internal fun stopWalkStop(seed: Int, walkLocs: Int, speed: Double, r: Double): SimulatedBlock {
    val count = 60 + walkLocs
    val truth = DoubleArray(count) { i ->
        when {
            i < 30 -> 0.0
            i < 30 + walkLocs -> speed * (i - 30 + 1)
            else -> speed * (walkLocs + 1)
        }
    }
    return noisy(Random(seed.toLong()), truth, sigmaOf(15.0), r)
}

/** 10 locs walking, a pause, 10 locs walking, in a straight line at ±15 m. */
internal fun pausedWalk(seed: Int, pauseLocs: Int, speed: Double, r: Double): SimulatedBlock {
    var position = 0.0
    val truth = DoubleArray(20 + pauseLocs) { i ->
        if (i < 10 || i >= 10 + pauseLocs) position += speed
        position
    }
    return noisy(Random(seed.toLong()), truth, sigmaOf(15.0), r)
}

/** 20–30 locs at one speed between stroll and normal, 4–6 right-angle turns, ±15 to 40 m per loc. */
internal fun cityBlockWalk(seed: Int, r: Double): SimulatedBlock {
    val random = seeded(seed)
    val count = 20 + random.nextInt(11)
    val turns = 4 + random.nextInt(3)
    var turnAt: List<Int>
    do {
        turnAt = (3 until count - 2).toMutableList().also { java.util.Collections.shuffle(it, random) }.take(turns).sorted()
    } while (turnAt.zipWithNext().any { (a, b) -> b - a < 2 })
    val speed = STROLL + random.nextDouble() * (NORMAL - STROLL)
    var heading = random.nextDouble() * 2 * PI
    val track = Track(count)
    val sigma = DoubleArray(count) { sigmaOf(15 + random.nextDouble() * 25) }
    for (i in 1 until count) {
        if (i in turnAt) heading += (if (random.nextBoolean()) 1 else -1) * PI / 2
        track.east[i] = track.east[i - 1] + speed * cos(heading)
        track.north[i] = track.north[i - 1] + speed * sin(heading)
    }
    val standard = random.noise(count, 1.0, r) // standardised error, then scaled per loc
    for (i in 0 until count) {
        track.east[i] += standard[i][0] * sigma[i]
        track.north[i] += standard[i][1] * sigma[i]
    }
    return track.block(sigma)
}

/**
 * A walk of 2–20 min (uniform) through streets: straight legs of 1–4 min (uniform) with right-angle turns left or right, one loc a minute from
 * the start, accuracy per loc uniform in [minAccuracy]..[maxAccuracy] m. The AR(1) noise is on the standardised error, multiplied by each loc's
 * σ and by [errorScale] (1.5 is a phone whose accuracy is optimistic).
 */
internal fun streetWalk(seed: Int, speed: Double, r: Double, minAccuracy: Double, maxAccuracy: Double, errorScale: Double): SimulatedBlock {
    val random = seeded(seed)
    val duration = 2 + random.nextDouble() * 18
    val count = duration.toInt() + 1
    var heading = random.nextDouble() * 2 * PI
    var turn = 1 + random.nextDouble() * 3
    val track = Track(count)
    for (i in 1 until count) {
        var at = i - 1.0
        var east = track.east[i - 1]
        var north = track.north[i - 1]
        while (turn < i) {
            east += speed * (turn - at) * cos(heading)
            north += speed * (turn - at) * sin(heading)
            at = turn
            heading += (if (random.nextBoolean()) 1 else -1) * PI / 2
            turn += 1 + random.nextDouble() * 3
        }
        track.east[i] = east + speed * (i - at) * cos(heading)
        track.north[i] = north + speed * (i - at) * sin(heading)
    }
    val sigma = DoubleArray(count) { sigmaOf(minAccuracy + random.nextDouble() * (maxAccuracy - minAccuracy)) }
    val standard = random.noise(count, 1.0, r)
    for (i in 0 until count) {
        track.east[i] += errorScale * standard[i][0] * sigma[i]
        track.north[i] += errorScale * standard[i][1] * sigma[i]
    }
    return track.block(sigma)
}

/** A part of a simulated day: the kind ("long", "walk", "pause3", …) and its locs [first, end). */
internal class Truth(val kind: String, val first: Int, val end: Int)

/** One block of 1 440 locs at ±15 m: four long stops and six pauses, two each of 3, 5 and 10 locs, between walks that turn every 5 locs. */
internal fun wholeDay(seed: Int, speed: Double, r: Double): Pair<SimulatedBlock, List<Truth>> {
    val random = Random(seed.toLong())
    val east = mutableListOf(0.0)
    val north = mutableListOf(0.0)
    val truth = mutableListOf<Truth>()
    var heading = 0.0

    fun stay(n: Int, kind: String) {
        val first = east.size
        repeat(n) {
            east += east.last()
            north += north.last()
        }
        truth += Truth(kind, first, east.size)
    }

    fun walk(n: Int) {
        val first = east.size
        heading = random.nextDouble() * 2 * PI
        for (i in 0 until n) {
            if (i > 0 && i % 5 == 0) heading += (if (random.nextBoolean()) 1 else -1) * PI / 2
            east += east.last() + speed * cos(heading)
            north += north.last() + speed * sin(heading)
        }
        truth += Truth("walk", first, east.size)
    }

    val pauses = mutableListOf(3, 3, 5, 5, 10, 10).also { java.util.Collections.shuffle(it, random) }
    stay(240, "long")
    pauses.forEachIndexed { i, k ->
        walk(8 + random.nextInt(12))
        stay(k, "pause$k")
        walk(8 + random.nextInt(12))
        if (i == 1 || i == 3) stay(if (i == 1) 150 else 120, "long")
    }
    stay(1440 - east.size, "long")
    val count = east.size
    val sigma = sigmaOf(15.0)
    val noise = random.noise(count, 1.0, r)
    val track = Track(count)
    for (i in 0 until count) {
        track.east[i] = east[i] + noise[i][0] * sigma
        track.north[i] = north[i] + noise[i][1] * sigma
    }
    return track.block(DoubleArray(count) { sigma }) to truth
}

/** How many locs of the segment lie in [first, end). */
internal fun SegmentRun.shared(first: Int, end: Int) = max(0, min(this.end, end) - max(this.first, first))

/** A Stop mostly inside the true pause and sharing at least 2 locs with it. */
internal fun foundPause(segments: List<SegmentRun>, first: Int, end: Int) = segments.any {
    val shared = it.shared(first, end)
    !it.isMove && shared >= 2 && shared >= min(end - first, it.end - it.first) / 2.0
}

internal fun near(a: Int, b: Int) = abs(a - b) <= 1
