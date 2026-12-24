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
 * The confidence in each class with any. Google's On foot already covers Walking and Running, so those two count only when it is
 * missing. Empty when the estimate says nothing about the classes, or the same about all four: that is how Google reports no idea.
 */
fun ActivityEstimate.confidencePerClass(): Map<ActivityClass, Int> {
    val hasOnFoot = (confidences[ActivityType.ON_FOOT] ?: 0) > 0
    val sums = classConfidences()
        .filterNot { (type, _) -> hasOnFoot && (type == ActivityType.WALKING || type == ActivityType.RUNNING) }
        .groupingBy { (type, _) -> requireNotNull(type.activityClass()) }
        .fold(0) { sum, (_, confidence) -> sum + confidence }
    val saysNothing = sums.size == ActivityClass.entries.size && sums.values.distinct().size == 1
    return if (saysNothing) emptyMap() else sums
}

/** The class with the highest [confidencePerClass], ties going to the class declared first. Null when the estimate says nothing. */
fun ActivityEstimate.activityClass(): ActivityClass? =
    confidencePerClass().entries.minWithOrNull(compareBy({ -it.value }, { it.key.ordinal }))?.key

/**
 * The reported types that have a class and some confidence, the most confident first (ties in the order of [ActivityType]): all that an
 * estimate says to the user.
 */
fun ActivityEstimate.classConfidences(): List<Pair<ActivityType, Int>> = ActivityType.entries
    .filter { it.activityClass() != null }
    .mapNotNull { type -> confidences[type]?.takeIf { it > 0 }?.let { type to it } }
    .sortedByDescending { it.second }
