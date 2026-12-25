package com.bagelorb.dudepark.domain.spots

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.domain.classification.ActivityPeriod

/** One line of why something is thought to stand at a spot. */
sealed interface StoryStep {
    val timeMillis: Long

    /** What the phone did from [timeMillis] to [endMillis]. */
    data class Activity(override val timeMillis: Long, val endMillis: Long, val activityClass: ActivityClass) : StoryStep

    /** The moment of the spot itself. */
    data class Parked(override val timeMillis: Long) : StoryStep
}

/**
 * What was done around a spot of [spotMillis], in time order, from the activity [periods] that touch `[fromMillis, toMillis]`. The spot
 * comes after the periods that began before it, so it reads: drove, parked, walked. Successive periods of one class are one step.
 */
fun spotStory(periods: List<ActivityPeriod>, spotMillis: Long, fromMillis: Long, toMillis: Long): List<StoryStep> {
    val near = periods.filter { it.endMillis >= fromMillis && it.startMillis <= toMillis }.sortedBy { it.startMillis }
    val (before, after) = near.partition { it.startMillis < spotMillis }
    return merged(before) + StoryStep.Parked(spotMillis) + merged(after)
}

private fun merged(periods: List<ActivityPeriod>): List<StoryStep> {
    val steps = mutableListOf<StoryStep.Activity>()
    periods.forEach { period ->
        val last = steps.lastOrNull()
        if (last != null && last.activityClass == period.activityClass) {
            steps[steps.lastIndex] = last.copy(endMillis = period.endMillis)
        } else {
            steps += StoryStep.Activity(period.startMillis, period.endMillis, period.activityClass)
        }
    }
    return steps
}
