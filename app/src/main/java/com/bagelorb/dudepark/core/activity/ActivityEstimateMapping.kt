package com.bagelorb.dudepark.core.activity

import android.content.Intent
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.google.android.gms.location.ActivityRecognitionResult
import com.google.android.gms.location.DetectedActivity
import java.time.Instant

/** The estimate in [intent], or null when it carries no Activity Recognition result. */
fun activityEstimateOf(intent: Intent): ActivityEstimate? =
    ActivityRecognitionResult.extractResult(intent)?.let { toActivityEstimate(it.time, it.probableActivities) }

/** Converts one Activity Recognition result (detection time in epoch millis plus its probable activities) to an [ActivityEstimate]. */
fun toActivityEstimate(timeMillis: Long, detected: List<DetectedActivity>): ActivityEstimate {
    val confidences = mutableMapOf<ActivityType, Int>()
    for (activity in detected) {
        val type = activity.type.toActivityType() ?: continue
        confidences[type] = maxOf(confidences[type] ?: 0, activity.confidence)
    }
    return ActivityEstimate(Instant.ofEpochMilli(timeMillis), confidences)
}

private fun Int.toActivityType(): ActivityType? = when (this) {
    DetectedActivity.IN_VEHICLE -> ActivityType.IN_VEHICLE
    DetectedActivity.ON_BICYCLE -> ActivityType.ON_BICYCLE
    DetectedActivity.ON_FOOT -> ActivityType.ON_FOOT
    DetectedActivity.WALKING -> ActivityType.WALKING
    DetectedActivity.RUNNING -> ActivityType.RUNNING
    DetectedActivity.STILL -> ActivityType.STILL
    DetectedActivity.TILTING -> ActivityType.TILTING
    DetectedActivity.UNKNOWN -> ActivityType.UNKNOWN
    else -> null
}
