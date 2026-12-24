package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import kotlin.math.abs

/** What is at the cursor; each part null when there is nothing there. */
data class CursorReadout(
    val timeMillis: Long,
    val estimate: ActivityEstimate?,
    val detected: ActivityClass?,
    val metersPerSecond: Float?,
)

/** [periods] and [speeds] in time order. The speed is that of the nearest loc within [maxGapMillis]. After [nowMillis] there is nothing. */
fun cursorReadout(
    timeMillis: Long,
    estimates: List<EstimateSpan>,
    periods: List<ActivityPeriod>,
    speeds: List<SpeedPoint>,
    maxGapMillis: Long,
    nowMillis: Long,
): CursorReadout {
    if (timeMillis > nowMillis) return CursorReadout(timeMillis, null, null, null)
    val after = speeds.firstIndexFrom(timeMillis)
    val nearest = listOfNotNull(speeds.getOrNull(after - 1), speeds.getOrNull(after)).minByOrNull { abs(it.timeMillis - timeMillis) }
    return CursorReadout(
        timeMillis,
        estimates.estimateAt(timeMillis),
        periods.periodAt(timeMillis)?.activityClass,
        nearest?.takeIf { abs(it.timeMillis - timeMillis) <= maxGapMillis }?.metersPerSecond,
    )
}

private fun List<ActivityPeriod>.periodAt(timeMillis: Long): ActivityPeriod? {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid].startMillis <= timeMillis) low = mid + 1 else high = mid
    }
    return getOrNull(low - 1)?.takeIf { timeMillis < it.endMillis }
}
