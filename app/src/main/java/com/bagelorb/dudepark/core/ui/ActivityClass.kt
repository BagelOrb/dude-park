package com.bagelorb.dudepark.core.ui

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import java.time.Duration
import java.time.Instant

/**
 * The colouring unit for activity: Google's eight types folded into five classes.
 * Declared in tie-break order: when two classes score the same, the earlier one wins.
 */
enum class ActivityClass { VEHICLE, BICYCLE, ON_FOOT, STILL, UNKNOWN }

fun ActivityType.activityClass(): ActivityClass = when (this) {
    ActivityType.IN_VEHICLE -> ActivityClass.VEHICLE
    ActivityType.ON_BICYCLE -> ActivityClass.BICYCLE
    ActivityType.ON_FOOT, ActivityType.WALKING, ActivityType.RUNNING -> ActivityClass.ON_FOOT
    ActivityType.STILL -> ActivityClass.STILL
    ActivityType.TILTING, ActivityType.UNKNOWN -> ActivityClass.UNKNOWN
}

/** The class with the highest total in [scores]; ties go to the earlier class, and no score above zero is [ActivityClass.UNKNOWN]. */
private fun <T : Number> Map<ActivityClass, T>.argmaxClass(): ActivityClass =
    entries.filter { it.value.toDouble() > 0 }.minWithOrNull(compareBy({ -it.value.toDouble() }, { it.key.ordinal }))?.key ?: ActivityClass.UNKNOWN

/** The one-class rule: sum the confidence per class and take the argmax. An empty or all-zero estimate is Unknown. */
fun ActivityEstimate.activityClass(): ActivityClass =
    confidences.entries.groupingBy { it.key.activityClass() }.fold(0) { sum, entry -> sum + entry.value }.argmaxClass()

/**
 * The class of the interval from [start] to [end]: the class with the most estimate time inside it.
 * Each estimate is valid from its time until the next estimate or [maxAge], whichever is earlier.
 * Classes in [exclude] are dropped before the argmax; with nothing left the result is Unknown.
 */
fun intervalClass(
    start: Instant,
    end: Instant,
    estimates: List<ActivityEstimate>,
    maxAge: Duration,
    exclude: Set<ActivityClass> = emptySet(),
): ActivityClass {
    val sorted = estimates.sortedBy { it.time }
    val millis = mutableMapOf<ActivityClass, Long>()
    sorted.forEachIndexed { index, estimate ->
        val validUntil = minOf(estimate.time.plus(maxAge), sorted.getOrNull(index + 1)?.time ?: Instant.MAX)
        val from = maxOf(estimate.time, start)
        val to = minOf(validUntil, end)
        if (to > from) millis.merge(estimate.activityClass(), Duration.between(from, to).toMillis(), Long::plus)
    }
    return millis.filterKeys { it !in exclude }.argmaxClass()
}
