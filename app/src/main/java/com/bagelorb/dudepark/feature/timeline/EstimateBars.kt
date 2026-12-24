package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.domain.detection.activityClass
import com.bagelorb.dudepark.domain.detection.classConfidences
import java.time.Duration
import java.time.Instant

/** One class of a bar, from [from] to [to] as fractions (0..1) of the bar's width. */
data class BarSegment(val activityClass: ActivityClass, val from: Float, val to: Float)

/** The Activity column's bar of one [estimate], from its time to [endMillis], with its class [segments] left to right. */
data class EstimateBar(val estimate: ActivityEstimate, val startMillis: Long, val endMillis: Long, val segments: List<BarSegment>)

/**
 * One bar per estimate, oldest first. A bar runs from its estimate's time until the next estimate, but at most [maxAge]: beyond that the
 * column stays empty, so recording gaps show. The segments are the four classes in their fixed order (Vehicle, Bicycle, On foot, Still),
 * each the summed confidence of its types, normalised to the sum over the four; an estimate that says nothing about them has no bar.
 */
fun estimateBars(estimates: List<ActivityEstimate>, maxAge: Duration): List<EstimateBar> {
    val sorted = estimates.sortedBy { it.time }
    return sorted.mapIndexedNotNull { index, estimate ->
        val end = minOf(estimate.time.plus(maxAge), sorted.getOrNull(index + 1)?.time ?: Instant.MAX)
        val segments = segmentsOf(estimate).takeIf { it.isNotEmpty() } ?: return@mapIndexedNotNull null
        EstimateBar(estimate, estimate.time.toEpochMilli(), end.toEpochMilli(), segments)
    }
}

private fun segmentsOf(estimate: ActivityEstimate): List<BarSegment> {
    val perClass = estimate.classConfidences().groupingBy { it.first.activityClass() }.fold(0) { sum, entry -> sum + entry.second }
    val total = perClass.values.sum()
    var cumulative = 0
    return ActivityClass.entries.mapNotNull { activityClass ->
        val share = perClass[activityClass]?.takeIf { it > 0 } ?: return@mapNotNull null
        val from = cumulative
        cumulative += share
        BarSegment(activityClass, from.toFloat() / total, cumulative.toFloat() / total)
    }
}

/**
 * The bars that overlap `[fromMillis, toMillis)`: the cull that keeps drawing proportional to what is on screen. The bars are in time order
 * and don't overlap, so both edges are found by binary search.
 */
fun List<EstimateBar>.visibleIn(fromMillis: Long, toMillis: Long): List<EstimateBar> {
    val first = firstIndexWhere { it.endMillis > fromMillis }
    val end = firstIndexWhere { it.startMillis >= toMillis }
    return if (first < end) subList(first, end) else emptyList()
}

private inline fun <T> List<T>.firstIndexWhere(predicate: (T) -> Boolean): Int {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (predicate(this[mid])) high = mid else low = mid + 1
    }
    return low
}
