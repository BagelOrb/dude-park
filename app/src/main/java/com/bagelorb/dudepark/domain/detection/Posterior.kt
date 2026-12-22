package com.bagelorb.dudepark.domain.detection

import kotlin.math.exp
import kotlin.math.ln

/*
 * The posterior over all segmentations of one block and the segmentation that agrees with it (docs/specs/track-segmentation.md, steps 2–5),
 * a port of `forward`, `stop_probability`, `labels` and `segment` of `scripts/segmentation/seg.py`. A Stop has at least `minStopLocs` locs,
 * a Move at least [MIN_MOVE_LOCS]. All are O(count²) at most, except the labelling, which is O(count); none keeps a count² matrix.
 */

/** The fewest locs of a Move: 2 fit a velocity exactly, so 3 is the shortest run that can speak against it. */
internal const val MIN_MOVE_LOCS = 3

/**
 * Terms below exp(−50) of the largest are not summed: even 100 000 of them together (2e−17) are below the rounding of a double
 * (1.1e−16) in a sum that is at least 1.
 */
private const val NEGLIGIBLE_LOG = -50.0

/** ln Σ exp of the first [size] [terms], in two passes: the maximum, then the exponentials relative to it. −∞ for no finite term. */
private fun logSumExp(terms: DoubleArray, size: Int): Double {
    var top = Double.NEGATIVE_INFINITY
    for (i in 0 until size) if (terms[i] > top) top = terms[i]
    if (top == Double.NEGATIVE_INFINITY) return top
    var sum = 0.0
    for (i in 0 until size) {
        val relative = terms[i] - top
        if (relative > NEGLIGIBLE_LOG) sum += exp(relative)
    }
    return top + ln(sum)
}

/**
 * F, as logs: `[j]` is ln of the sum, over all segmentations of locs `[0, j)`, of exp(−c/2) over their segments. [checkCancelled] is called
 * once per end. Fails when the whole block has no finite sum.
 */
internal fun forwardSums(count: Int, costs: SegmentCosts, minStopLocs: Int, checkCancelled: () -> Unit = {}): DoubleArray {
    val forward = DoubleArray(count + 1) { Double.NEGATIVE_INFINITY }
    forward[0] = 0.0
    val terms = DoubleArray(2 * count)
    for (end in MIN_MOVE_LOCS..count) {
        checkCancelled()
        var size = 0
        for (first in 0..end - MIN_MOVE_LOCS) {
            val before = forward[first]
            if (before == Double.NEGATIVE_INFINITY) continue
            val stop = costs.stop(first, end)
            terms[size++] = before - costs.move(first, end, stop) / 2
            if (end - first >= minStopLocs) terms[size++] = before - stop / 2
        }
        forward[end] = logSumExp(terms, size)
    }
    check(count < MIN_MOVE_LOCS || forward[count].isFinite()) { "No segmentation of $count locs has a finite cost" }
    return forward
}

/**
 * P(Stop) of each loc: the posterior probability, over all segmentations, that it lies in a Stop, from the [forward] sums and the backward
 * sums computed here. [checkCancelled] is called once per start.
 */
internal fun stopProbabilities(
    count: Int,
    costs: SegmentCosts,
    minStopLocs: Int,
    forward: DoubleArray,
    checkCancelled: () -> Unit = {},
): DoubleArray {
    val backward = DoubleArray(count + 1) { Double.NEGATIVE_INFINITY }
    backward[count] = 0.0
    val terms = DoubleArray(2 * count)
    // ln of exp(−c_Stop/2) B(end) for the Stop from the current start to each end.
    val stopTerms = DoubleArray(count + 1)
    // What the probability of being in a Stop gains at each loc: Stops starting there, minus Stops that ended before it.
    val change = DoubleArray(count + 1)
    for (first in count - MIN_MOVE_LOCS downTo 0) {
        checkCancelled()
        var size = 0
        for (end in first + MIN_MOVE_LOCS..count) {
            stopTerms[end] = Double.NEGATIVE_INFINITY
            val after = backward[end]
            if (after == Double.NEGATIVE_INFINITY) continue
            val stop = costs.stop(first, end)
            terms[size++] = after - costs.move(first, end, stop) / 2
            if (end - first >= minStopLocs) {
                stopTerms[end] = after - stop / 2
                terms[size++] = stopTerms[end]
            }
        }
        backward[first] = logSumExp(terms, size)
        for (end in first + minStopLocs..count) {
            val exponent = forward[first] + stopTerms[end] - forward[count]
            if (exponent > NEGLIGIBLE_LOG) {
                val probability = exp(exponent)
                change[first] += probability
                change[end] -= probability
            }
        }
    }
    var sum = 0.0
    return DoubleArray(count) {
        sum += change[it]
        sum
    }
}

/**
 * Stop (true) or Move per loc, in runs of at least [minStopLocs] Stop locs and [MIN_MOVE_LOCS] Move locs, so that the expected number of
 * locs labelled right is largest: the sum of [stopProbability] over Stop locs plus 1 − it over Move locs. A run ending at a loc starts
 * at its best start (the earliest on a tie), and a Stop run is taken only when it beats the Move run strictly. O(locs), with running
 * maxima.
 */
internal fun labelStops(stopProbability: DoubleArray, minStopLocs: Int): BooleanArray {
    val count = stopProbability.size
    // What labelling the locs before an index Stop instead of Move adds.
    val gain = DoubleArray(count + 1)
    for (i in 0 until count) gain[i + 1] = gain[i] + (2 * stopProbability[i] - 1)
    val best = DoubleArray(count + 1) { Double.NEGATIVE_INFINITY }
    best[0] = 0.0
    val start = IntArray(count + 1)
    val stopped = BooleanArray(count + 1)
    var moveFrom = -1
    var stopFrom = -1
    for (end in MIN_MOVE_LOCS..count) {
        val moveCandidate = end - MIN_MOVE_LOCS
        if (moveFrom < 0 || best[moveCandidate] > best[moveFrom]) moveFrom = moveCandidate
        best[end] = best[moveFrom]
        start[end] = moveFrom
        if (end >= minStopLocs) {
            val stopCandidate = end - minStopLocs
            if (stopFrom < 0 || best[stopCandidate] - gain[stopCandidate] > best[stopFrom] - gain[stopFrom]) stopFrom = stopCandidate
            val run = best[stopFrom] + gain[end] - gain[stopFrom]
            if (run > best[end]) {
                best[end] = run
                start[end] = stopFrom
                stopped[end] = true
            }
        }
    }
    val labels = BooleanArray(count)
    var end = count
    while (end >= MIN_MOVE_LOCS) {
        labels.fill(stopped[end], start[end], end)
        end = start[end]
    }
    return labels
}

/**
 * The segmentation with the lowest Σ c whose Stops cover only locs labelled Stop in [stops] and whose Moves only the others; on a tie the
 * earlier start wins. A run of equal labels may hold several segments. [checkCancelled] is called once per end.
 */
internal fun cheapestWithinRuns(
    stops: BooleanArray,
    costs: SegmentCosts,
    minStopLocs: Int,
    checkCancelled: () -> Unit = {},
): List<SegmentRun> {
    val count = stops.size
    val best = DoubleArray(count + 1) { Double.POSITIVE_INFINITY }
    best[0] = 0.0
    val start = IntArray(count + 1)
    var runFirst = 0
    for (end in 1..count) {
        checkCancelled()
        val isStop = stops[end - 1]
        if (end > 1 && isStop != stops[end - 2]) runFirst = end - 1
        for (first in runFirst..end - if (isStop) minStopLocs else MIN_MOVE_LOCS) {
            val before = best[first]
            if (before == Double.POSITIVE_INFINITY) continue
            val stop = costs.stop(first, end)
            val cost = before + if (isStop) stop else costs.move(first, end, stop)
            if (cost < best[end]) {
                best[end] = cost
                start[end] = first
            }
        }
    }
    check(count == 0 || best[count].isFinite()) { "No segmentation of $count locs has a finite cost" }
    val segments = ArrayDeque<SegmentRun>()
    var end = count
    while (end > 0) {
        segments.addFirst(SegmentRun(start[end], end, isMove = !stops[end - 1]))
        end = start[end]
    }
    return segments.toList()
}
