package com.bagelorb.dudepark.domain.detection

import java.util.stream.Collectors
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/*
 * The criterion of docs/specs/track-segmentation.md on one block of fitted locs, a port of `scripts/segmentation/seg.py`: the marginal
 * likelihood of Stop and Move segments with heteroscedastic AR(1) errors, the correlation ρ chosen from a grid. The order of the floating-point
 * operations follows the reference, so the decisions are the same.
 */

/** The values of ρ (correlation between successive locs at the median interval) that are tried. Numerical resolution, not a tuned penalty. */
internal val RHO_GRID = listOf(0.0, 0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.65, 0.7, 0.75, 0.8, 0.85, 0.9, 0.93)

/** The fewest locs of a segment: 2 fit a velocity exactly, so 3 is the shortest run that can speak against a Move. */
internal const val MIN_SEGMENT_LOCS = 3

/** The two physical constants: the walking speed V (sd of a Move's velocity) and σ_p = V × reach (sd of a segment's position prior). */
internal class SegmentationPriors(val walkingSpeedMetersPerMinute: Double, val positionReachMinutes: Double)

/** A segment of one block: the locs `[first, end)`, and the velocity of a Move (metres per minute, east and north). */
internal data class SegmentRun(
    val first: Int,
    val end: Int,
    val isMove: Boolean,
    val eastMetersPerMinute: Double = 0.0,
    val northMetersPerMinute: Double = 0.0,
)

/** The segments of a block, the ρ chosen with them and the criterion C. */
internal class BlockFit(val segments: List<SegmentRun>, val rho: Double, val cost: Double)

/** The cheapest split into segments of one ρ, and what it costs (without ρ's log-determinant). */
internal class Partition(val segments: List<SegmentRun>, val cost: Double)

/** The cost c of a segment `[first, end)` as a Stop and as a Move; [move] is given the Stop's cost of the same locs. */
internal interface SegmentCosts {
    fun stop(first: Int, end: Int): Double
    fun move(first: Int, end: Int, stopCost: Double): Double
}

/** ρ_i = ρ^(Δt_i / Δt_med), the correlation of loc i with the one before it; 0 for the first. [minutes] are increasing. */
internal fun correlations(minutes: DoubleArray, rho: Double): DoubleArray {
    val steps = DoubleArray(minutes.size - 1) { minutes[it + 1] - minutes[it] }
    val sorted = steps.sortedArray()
    val median = (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2
    return DoubleArray(minutes.size) { if (it == 0) 0.0 else rho.pow(steps[it - 1] / median) }
}

/**
 * The whitened rows of a block as prefix sums, so a segment's cost takes constant time. The first loc is not whitened; every other row is
 * (value/σ − ρ_i · previous value/σ) / √(1 − ρ_i²), for the positions and for the regressors 1 and t (minutes, centred on the block's mean).
 */
internal class WhitenedBlock(
    east: DoubleArray,
    north: DoubleArray,
    minutes: DoubleArray,
    sigma: DoubleArray,
    rho: DoubleArray,
    priors: SegmentationPriors,
) : SegmentCosts {
    private val count = minutes.size
    private val q00 = DoubleArray(count + 1)
    private val q01 = DoubleArray(count + 1)
    private val q11 = DoubleArray(count + 1)
    private val u0East = DoubleArray(count + 1)
    private val u0North = DoubleArray(count + 1)
    private val u1East = DoubleArray(count + 1)
    private val u1North = DoubleArray(count + 1)
    private val yy = DoubleArray(count + 1)

    private val positionVariance = (priors.walkingSpeedMetersPerMinute * priors.positionReachMinutes).pow(2)
    private val velocityVariance = priors.walkingSpeedMetersPerMinute * priors.walkingSpeedMetersPerMinute
    private val segmentType = 2 * ln(2.0)

    init {
        val mean = minutes.average()
        var previousA = 0.0
        var previousT = 0.0
        for (i in 0 until count) {
            val a = 1.0 / sigma[i]
            val t = minutes[i] - mean
            var r0 = a
            var r1 = t * a
            var yEast = east[i] * a
            var yNorth = north[i] * a
            if (i > 0) {
                val s = sqrt(1 - rho[i] * rho[i])
                r0 = (a - rho[i] * previousA) / s
                r1 = (t * a - rho[i] * previousT * previousA) / s
                yEast = (east[i] * a - rho[i] * east[i - 1] * previousA) / s
                yNorth = (north[i] * a - rho[i] * north[i - 1] * previousA) / s
            }
            q00[i + 1] = q00[i] + r0 * r0
            q01[i + 1] = q01[i] + r0 * r1
            q11[i + 1] = q11[i] + r1 * r1
            u0East[i + 1] = u0East[i] + r0 * yEast
            u0North[i + 1] = u0North[i] + r0 * yNorth
            u1East[i + 1] = u1East[i] + r1 * yEast
            u1North[i + 1] = u1North[i] + r1 * yNorth
            yy[i + 1] = yy[i] + (yEast * yEast + yNorth * yNorth)
            previousA = a
            previousT = t
        }
    }

    /** YY − |U0|²/Q00 + 2 ln(1 + σ_p² Q00) + 2 ln 2: the position integrated out, plus the segment's type. */
    override fun stop(first: Int, end: Int): Double {
        val weight = q00[end] - q00[first]
        val east = u0East[end] - u0East[first]
        val north = u0North[end] - u0North[first]
        return (yy[end] - yy[first]) - (east * east + north * north) / weight + 2 * ln1p(positionVariance * weight) + segmentType
    }

    /** The Stop's cost with the velocity integrated out too (prior N(0, V²) per axis). */
    override fun move(first: Int, end: Int, stopCost: Double): Double {
        val weight = q00[end] - q00[first]
        val cross = q01[end] - q01[first]
        val spread = max((q11[end] - q11[first]) - cross * cross / weight, 0.0)
        val ratio = cross / weight
        val east = (u1East[end] - u1East[first]) - (u0East[end] - u0East[first]) * ratio
        val north = (u1North[end] - u1North[first]) - (u0North[end] - u0North[first]) * ratio
        return stopCost - (east * east + north * north) / (spread + 1 / velocityVariance) + 2 * ln1p(velocityVariance * spread)
    }

    /** [run] as a Move: its velocity, the posterior mean of the slope of the fit. */
    fun withVelocity(run: SegmentRun): SegmentRun {
        val weight = q00[run.end] - q00[run.first]
        val cross = q01[run.end] - q01[run.first]
        val spread = max((q11[run.end] - q11[run.first]) - cross * cross / weight, 0.0)
        val ratio = cross / weight
        val precision = spread + 1 / velocityVariance
        return run.copy(
            eastMetersPerMinute = ((u1East[run.end] - u1East[run.first]) - (u0East[run.end] - u0East[run.first]) * ratio) / precision,
            northMetersPerMinute = ((u1North[run.end] - u1North[run.first]) - (u0North[run.end] - u0North[run.first]) * ratio) / precision,
        )
    }
}

/**
 * The exact O(count²) dynamic program: F(j) = min over i of F(i − 1) + min(c_Stop, c_Move) of the segment i..j of at least
 * [MIN_SEGMENT_LOCS] locs. On a tie a Stop beats a Move and then the earlier start beats the later one. [checkCancelled] is called once
 * per end.
 */
internal fun optimalPartition(count: Int, costs: SegmentCosts, checkCancelled: () -> Unit = {}): Partition {
    val best = DoubleArray(count + 1) { Double.POSITIVE_INFINITY }
    best[0] = 0.0
    val start = IntArray(count + 1)
    val moving = BooleanArray(count + 1)
    for (end in MIN_SEGMENT_LOCS..count) {
        checkCancelled()
        var stopCost = Double.POSITIVE_INFINITY
        var stopStart = -1
        var moveCost = Double.POSITIVE_INFINITY
        var moveStart = -1
        for (first in 0..end - MIN_SEGMENT_LOCS) {
            val before = best[first]
            if (before == Double.POSITIVE_INFINITY) continue
            val stop = costs.stop(first, end)
            val move = costs.move(first, end, stop) + before
            if (stop + before < stopCost) {
                stopCost = stop + before
                stopStart = first
            }
            if (move < moveCost) {
                moveCost = move
                moveStart = first
            }
        }
        val isMove = moveCost < stopCost
        best[end] = if (isMove) moveCost else stopCost
        start[end] = if (isMove) moveStart else stopStart
        moving[end] = isMove
    }

    check(count < MIN_SEGMENT_LOCS || best[count] != Double.POSITIVE_INFINITY) { "No segmentation of $count locs has a finite cost" }
    val segments = ArrayDeque<SegmentRun>()
    var end = count
    while (end >= MIN_SEGMENT_LOCS && best[end] != Double.POSITIVE_INFINITY) {
        segments.addFirst(SegmentRun(start[end], end, moving[end]))
        end = start[end]
    }
    return Partition(segments.toList(), best[count])
}

/**
 * Chooses ρ and the segmentation of one block jointly, as the pair with the lowest C = 2 Σ ln(1 − ρ_i²) + Σ c; on a tie the smaller ρ.
 * [east] and [north] are metres, [minutes] increasing, [sigma] metres per axis. A block of fewer than [MIN_SEGMENT_LOCS] locs has no segment.
 * The values of ρ are fitted in parallel, so [checkCancelled] must be safe to call from several threads.
 */
internal fun fitBlock(
    east: DoubleArray,
    north: DoubleArray,
    minutes: DoubleArray,
    sigma: DoubleArray,
    priors: SegmentationPriors,
    checkCancelled: () -> Unit = {},
): BlockFit {
    val none = BlockFit(emptyList(), 0.0, Double.POSITIVE_INFINITY)
    if (minutes.size < MIN_SEGMENT_LOCS) return none
    val fits = RHO_GRID.parallelStream().map { rho ->
        val correlations = correlations(minutes, rho)
        val block = WhitenedBlock(east, north, minutes, sigma, correlations, priors)
        val partition = optimalPartition(minutes.size, block, checkCancelled)
        var determinant = 0.0
        for (i in 1 until minutes.size) determinant += ln(1 - correlations[i] * correlations[i])
        val segments = partition.segments.map { if (it.isMove) block.withVelocity(it) else it }
        BlockFit(segments, rho, partition.cost + 2 * determinant)
    }.collect(Collectors.toList()) // in the grid's order
    var best = none
    for (fit in fits) if (fit.cost < best.cost) best = fit
    return best
}
