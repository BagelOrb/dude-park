package com.bagelorb.dudepark.core.model

import java.time.Instant

/** What Google's Activity Recognition can report. */
enum class ActivityType { IN_VEHICLE, ON_BICYCLE, ON_FOOT, WALKING, RUNNING, STILL, TILTING, UNKNOWN }

/**
 * Google's estimate of how the user is moving at [time]: a confidence (0–100) per activity type.
 * A type missing from [confidences] was not reported.
 */
data class ActivityEstimate(val time: Instant, val confidences: Map<ActivityType, Int>) {
    /** The reported type with the highest confidence, or null when nothing was reported. Ties go to the first type declared. */
    fun mostLikely(): Pair<ActivityType, Int>? =
        ActivityType.entries.mapNotNull { type -> confidences[type]?.let { type to it } }.maxByOrNull { it.second }
}
