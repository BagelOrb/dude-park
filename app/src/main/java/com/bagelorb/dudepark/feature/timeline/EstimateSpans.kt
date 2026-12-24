package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.domain.detection.classConfidences
import java.time.Duration
import java.time.Instant

/** The time `[startMillis, endMillis)` in which [estimate] is the one that counts. */
data class EstimateSpan(val estimate: ActivityEstimate, val startMillis: Long, val endMillis: Long)

/**
 * One span per estimate, oldest first: from its time until the next estimate, but at most [maxAge]. An estimate that says nothing about
 * the four classes has none, but still ends the one before.
 */
fun estimateSpans(estimates: List<ActivityEstimate>, maxAge: Duration): List<EstimateSpan> {
    val sorted = estimates.sortedBy { it.time }
    return sorted.mapIndexedNotNull { index, estimate ->
        if (estimate.classConfidences().isEmpty()) return@mapIndexedNotNull null
        val end = minOf(estimate.time.plus(maxAge), sorted.getOrNull(index + 1)?.time ?: Instant.MAX)
        EstimateSpan(estimate, estimate.time.toEpochMilli(), end.toEpochMilli())
    }
}

/** The estimate that counts at [timeMillis], or null, by binary search: the spans are in time order and don't overlap. */
fun List<EstimateSpan>.estimateAt(timeMillis: Long): ActivityEstimate? {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid].endMillis > timeMillis) high = mid else low = mid + 1
    }
    return getOrNull(low)?.takeIf { it.startMillis <= timeMillis }?.estimate
}
