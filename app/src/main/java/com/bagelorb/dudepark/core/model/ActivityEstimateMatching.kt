package com.bagelorb.dudepark.core.model

import java.time.Duration
import java.time.Instant

/** The estimate that belongs to a loc taken at [locTime]: the latest one at or before it, at most [maxAge] earlier. */
fun estimateFor(locTime: Instant, estimates: List<ActivityEstimate>, maxAge: Duration): ActivityEstimate? {
    val earliest = locTime.minus(maxAge)
    return estimates.filter { it.time <= locTime && it.time >= earliest }.maxByOrNull { it.time }
}
