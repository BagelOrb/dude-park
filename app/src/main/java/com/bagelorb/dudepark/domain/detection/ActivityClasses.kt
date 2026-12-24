package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType

/** The class of the type; null for Tilting and Unknown, which say nothing about how one moves. */
fun ActivityType.activityClass(): ActivityClass? = when (this) {
    ActivityType.IN_VEHICLE -> ActivityClass.VEHICLE
    ActivityType.ON_BICYCLE -> ActivityClass.BICYCLE
    ActivityType.ON_FOOT, ActivityType.WALKING, ActivityType.RUNNING -> ActivityClass.ON_FOOT
    ActivityType.STILL -> ActivityClass.STILL
    ActivityType.TILTING, ActivityType.UNKNOWN -> null
}

/**
 * The one-class rule: sum the confidence per class and take the highest, ties going to the class declared first. Null when the estimate
 * says nothing about any class.
 */
fun ActivityEstimate.activityClass(): ActivityClass? {
    val sums = classConfidences().groupingBy { it.first.activityClass() }.fold(0) { sum, entry -> sum + entry.second }
    return sums.entries.minWithOrNull(compareBy({ -it.value }, { it.key?.ordinal }))?.key
}

/**
 * The reported types that have a class and some confidence, the most confident first (ties in the order of [ActivityType]): all that an
 * estimate says to the user.
 */
fun ActivityEstimate.classConfidences(): List<Pair<ActivityType, Int>> = ActivityType.entries
    .filter { it.activityClass() != null }
    .mapNotNull { type -> confidences[type]?.takeIf { it > 0 }?.let { type to it } }
    .sortedByDescending { it.second }
