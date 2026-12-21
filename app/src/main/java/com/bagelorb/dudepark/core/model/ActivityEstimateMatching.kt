package com.bagelorb.dudepark.core.model

import java.time.Duration
import java.time.Instant

/** How much older than a fix an estimate may be and still belong to it. */
val MAX_ESTIMATE_AGE: Duration = Duration.ofMinutes(2)

/** The estimate that belongs to a fix taken at [fixTime]: the latest one at or before it, at most [MAX_ESTIMATE_AGE] earlier. */
fun estimateFor(fixTime: Instant, estimates: List<ActivityEstimate>): ActivityEstimate? {
    val earliest = fixTime.minus(MAX_ESTIMATE_AGE)
    return estimates.filter { it.time <= fixTime && it.time >= earliest }.maxByOrNull { it.time }
}
