package com.bagelorb.dudepark.core.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.domain.detection.classConfidences

/** Null for Tilting and Unknown, which no text shows. */
@StringRes
private fun ActivityType.label(): Int? = when (this) {
    ActivityType.IN_VEHICLE -> R.string.activity_type_in_vehicle
    ActivityType.ON_BICYCLE -> R.string.activity_type_on_bicycle
    ActivityType.ON_FOOT -> R.string.activity_type_on_foot
    ActivityType.WALKING -> R.string.activity_type_walking
    ActivityType.RUNNING -> R.string.activity_type_running
    ActivityType.STILL -> R.string.activity_type_still
    ActivityType.TILTING, ActivityType.UNKNOWN -> null
}

@StringRes
fun ActivityClass.label(): Int = when (this) {
    ActivityClass.VEHICLE -> R.string.activity_class_vehicle
    ActivityClass.BICYCLE -> R.string.activity_class_bicycle
    ActivityClass.ON_FOOT -> R.string.activity_class_on_foot
    ActivityClass.STILL -> R.string.activity_class_still
}

/** The most likely type and its confidence, e.g. "Walking (80%)"; null if the estimate says nothing about a class. */
@Composable
fun ActivityEstimate.mostLikelyText(): String? = confidenceTexts().firstOrNull()

/** Every type of [classConfidences] with its confidence, most confident first, e.g. "Walking (80%)". */
@Composable
fun ActivityEstimate.confidenceTexts(): List<String> = classConfidences().mapNotNull { (type, confidence) ->
    type.label()?.let { stringResource(R.string.activity_estimate, stringResource(it), confidence) }
}
