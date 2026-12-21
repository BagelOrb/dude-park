package com.bagelorb.dudepark.core.model

import java.time.Duration
import java.time.Instant

/** The estimate that belongs to a fix taken at [fixTime]: the latest one at or before it, at most [maxAge] earlier. */
fun estimateFor(fixTime: Instant, estimates: List<ActivityEstimate>, maxAge: Duration): ActivityEstimate? {
    val earliest = fixTime.minus(maxAge)
    return estimates.filter { it.time <= fixTime && it.time >= earliest }.maxByOrNull { it.time }
}
