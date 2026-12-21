package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.LocationFix
import java.time.Duration
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/**
 * Explains the track as a sequence of [TrackSegment.Stop]s and [TrackSegment.Move]s of lowest total cost (docs/specs/track-segmentation.md).
 * A segment costs κ·χ² + c·k/2 with c = −2 ln α, κ = n_eff / n, and k = 2 (Stop) or 4 (Move, from 3 fixes); the cost of a single fix is a Stop's.
 * An exact dynamic programme runs per block of fixes, in O(m²) for m fixes. A block ends at a gap longer than [DetectionSettings.maxGap] and at a
 * fix without usable accuracy (none, 0 or worse than [DetectionSettings.maxJoinAccuracyMeters]): that fix is a [TrackSegment.Lone] outside the fit,
 * like a gap, and bridging (T12) joins the stops on either side when they are at one spot. [fixes] may come in any order.
 */
fun segmentTrack(fixes: List<LocationFix>, settings: DetectionSettings): List<TrackSegment> {
    val segments = mutableListOf<TrackSegment>()
    var block = mutableListOf<LocationFix>()

    fun close() {
        if (block.isNotEmpty()) segments += segmentBlock(block, settings)
        block = mutableListOf()
    }

    for (fix in fixes.sortedBy { it.time }) {
        when {
            !fix.hasUsableAccuracy(settings) -> {
                close()
                segments += TrackSegment.Lone(fix)
            }
            block.isNotEmpty() && Duration.between(block.last().time, fix.time) > settings.maxGap -> {
                close()
                block += fix
            }
            else -> block += fix
        }
    }
    close()
    return segments
}

/** Whether the fix has an accuracy above 0 and at most [DetectionSettings.maxJoinAccuracyMeters]: only such fixes take part in the fit. */
internal fun LocationFix.hasUsableAccuracy(settings: DetectionSettings): Boolean =
    accuracyMeters?.let { it > 0f && it <= settings.maxJoinAccuracyMeters } == true

private fun segmentBlock(fixes: List<LocationFix>, settings: DetectionSettings): List<TrackSegment> {
    val costs = BlockCosts(fixes, settings)
    val count = fixes.size
    // best[j + 1]: the lowest cost of fixes 0..j; first[j] and moving[j]: the start and kind of the last segment of that optimum.
    val best = DoubleArray(count + 1)
    val first = IntArray(count)
    val moving = BooleanArray(count)
    for (j in 0 until count) {
        var bestCost = Double.POSITIVE_INFINITY
        for (i in 0..j) {
            val stop = costs.stopCost(i, j)
            val move = if (j - i >= 2) costs.moveCost(i, j) else Double.POSITIVE_INFINITY
            val isMove = move < stop
            val total = best[i] + if (isMove) move else stop
            if (total < bestCost) {
                bestCost = total
                first[j] = i
                moving[j] = isMove
            }
        }
        best[j + 1] = bestCost
    }

    val segments = ArrayDeque<TrackSegment>()
    var last = count - 1
    while (last >= 0) {
        val start = first[last]
        val run = fixes.subList(start, last + 1)
        segments.addFirst(
            when {
                run.size == 1 -> TrackSegment.Lone(run.single())
                moving[last] -> costs.velocity(start, last).let { (east, north) -> TrackSegment.Move(run.toList(), east, north) }
                else -> TrackSegment.Stop(run.toList())
            },
        )
        last = start - 1
    }
    return segments.toList()
}

/**
 * The cost of every run of fixes i..j of one block in O(1), from prefix sums of w, w·x, w·y, w·(x² + y²), w·t, w·t², w·t·x, w·t·y and min(Δt, τ).
 * Position is in metres east and north of the block's first fix (equirectangular), time in seconds from it, as doubles.
 */
internal class BlockCosts(fixes: List<LocationFix>, settings: DetectionSettings) {
    private val penaltyPerParameter = -2 * kotlin.math.ln(settings.significance) / 2
    private val correlationSeconds = settings.errorCorrelation.toMillis() / MILLIS_PER_SECOND

    private val w = DoubleArray(fixes.size + 1)
    private val wx = DoubleArray(fixes.size + 1)
    private val wy = DoubleArray(fixes.size + 1)
    private val wpp = DoubleArray(fixes.size + 1)
    private val wt = DoubleArray(fixes.size + 1)
    private val wtt = DoubleArray(fixes.size + 1)
    private val wtx = DoubleArray(fixes.size + 1)
    private val wty = DoubleArray(fixes.size + 1)

    /** Σ min(Δt, τ) over the intervals up to each fix: entry k + 1 covers the intervals up to fix k. */
    private val interval = DoubleArray(fixes.size + 1)

    init {
        val origin = fixes.first()
        val metersPerDegreeLatitude = Math.PI / 180 * EARTH_RADIUS_METERS
        val metersPerDegreeLongitude = metersPerDegreeLatitude * cos(Math.toRadians(origin.latitude))
        var previousSeconds = 0.0
        fixes.forEachIndexed { k, fix ->
            val x = (fix.longitude - origin.longitude) * metersPerDegreeLongitude
            val y = (fix.latitude - origin.latitude) * metersPerDegreeLatitude
            val t = Duration.between(origin.time, fix.time).toMillis() / MILLIS_PER_SECOND
            val sigma = sigmaFromAccuracy(requireNotNull(fix.accuracyMeters).toDouble())
            val weight = 1 / (sigma * sigma)
            w[k + 1] = w[k] + weight
            wx[k + 1] = wx[k] + weight * x
            wy[k + 1] = wy[k] + weight * y
            wpp[k + 1] = wpp[k] + weight * (x * x + y * y)
            wt[k + 1] = wt[k] + weight * t
            wtt[k + 1] = wtt[k] + weight * t * t
            wtx[k + 1] = wtx[k] + weight * t * x
            wty[k + 1] = wty[k] + weight * t * y
            interval[k + 1] = interval[k] + if (k == 0) 0.0 else min(t - previousSeconds, correlationSeconds)
            previousSeconds = t
        }
    }

    private fun sum(prefix: DoubleArray, i: Int, j: Int) = prefix[j + 1] - prefix[i]

    /** κ = n_eff / n of fixes i..j, with n_eff = 1 + Σ min(Δt, τ) / τ over their intervals. */
    private fun kappa(i: Int, j: Int): Double = (1 + (interval[j + 1] - interval[i + 1]) / correlationSeconds) / (j - i + 1)

    /** χ² around the weighted mean position of fixes i..j. */
    private fun stopMisfit(i: Int, j: Int): Double {
        val sx = sum(wx, i, j)
        val sy = sum(wy, i, j)
        return max(0.0, sum(wpp, i, j) - (sx * sx + sy * sy) / sum(w, i, j))
    }

    /** κ·χ²_S + c (k = 2) of fixes i..j; a single fix costs c. */
    fun stopCost(i: Int, j: Int): Double = kappa(i, j) * stopMisfit(i, j) + 2 * penaltyPerParameter

    /** κ·χ²_M + 2c (k = 4) of fixes i..j (at least 3); infinite when all fixes are at one moment, which fixes no velocity. */
    fun moveCost(i: Int, j: Int): Double {
        val fit = velocityFit(i, j) ?: return Double.POSITIVE_INFINITY
        val misfit = min(stopMisfit(i, j), max(0.0, stopMisfit(i, j) - fit.explained))
        return kappa(i, j) * misfit + 4 * penaltyPerParameter
    }

    /** The velocity (east, north in m/s) of the weighted least-squares line through fixes i..j; (0, 0) when they are at one moment. */
    fun velocity(i: Int, j: Int): Pair<Double, Double> = velocityFit(i, j)?.let { it.east to it.north } ?: (0.0 to 0.0)

    private class VelocityFit(val east: Double, val north: Double, val explained: Double)

    private fun velocityFit(i: Int, j: Int): VelocityFit? {
        val weight = sum(w, i, j)
        val st = sum(wt, i, j)
        val centredTT = sum(wtt, i, j) - st * st / weight
        if (centredTT <= MIN_TIME_VARIANCE * weight) return null
        val centredTX = sum(wtx, i, j) - st * sum(wx, i, j) / weight
        val centredTY = sum(wty, i, j) - st * sum(wy, i, j) / weight
        return VelocityFit(centredTX / centredTT, centredTY / centredTT, (centredTX * centredTX + centredTY * centredTY) / centredTT)
    }

    private companion object {
        const val MILLIS_PER_SECOND = 1000.0
        const val EARTH_RADIUS_METERS = 6_371_008.8

        /** Fixes whose weighted time variance (s²) is below this count as one moment. */
        const val MIN_TIME_VARIANCE = 1e-6
    }
}
