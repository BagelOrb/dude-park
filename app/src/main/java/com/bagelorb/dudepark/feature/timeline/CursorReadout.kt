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

/** [periods] and [speeds] in time order. The speed is that of the nearest loc within [maxGapMillis]. */
fun cursorReadout(
    timeMillis: Long,
    bars: List<EstimateBar>,
    periods: List<ActivityPeriod>,
    speeds: List<SpeedPoint>,
    maxGapMillis: Long,
): CursorReadout {
    val after = speeds.firstIndexFrom(timeMillis)
    val nearest = listOfNotNull(speeds.getOrNull(after - 1), speeds.getOrNull(after)).minByOrNull { abs(it.timeMillis - timeMillis) }
    return CursorReadout(
        timeMillis,
        bars.visibleIn(timeMillis, timeMillis + 1).firstOrNull()?.estimate,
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
