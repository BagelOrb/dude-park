package com.bagelorb.dudepark.core.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType

@StringRes
private fun ActivityType.label(): Int = when (this) {
    ActivityType.IN_VEHICLE -> R.string.activity_type_in_vehicle
    ActivityType.ON_BICYCLE -> R.string.activity_type_on_bicycle
    ActivityType.ON_FOOT -> R.string.activity_type_on_foot
    ActivityType.WALKING -> R.string.activity_type_walking
    ActivityType.RUNNING -> R.string.activity_type_running
    ActivityType.STILL -> R.string.activity_type_still
    ActivityType.TILTING -> R.string.activity_type_tilting
    ActivityType.UNKNOWN -> R.string.activity_type_unknown
}

@StringRes
fun ActivityClass.label(): Int = when (this) {
    ActivityClass.VEHICLE -> R.string.activity_class_vehicle
    ActivityClass.BICYCLE -> R.string.activity_class_bicycle
    ActivityClass.ON_FOOT -> R.string.activity_class_on_foot
    ActivityClass.STILL -> R.string.activity_class_still
    ActivityClass.UNKNOWN -> R.string.activity_class_unknown
}

/** The most likely type and its confidence, e.g. "Walking (80%)"; null if the estimate reports nothing. */
@Composable
fun ActivityEstimate.mostLikelyText(): String? = mostLikely()?.let { (type, confidence) ->
    stringResource(R.string.activity_estimate, stringResource(type.label()), confidence)
}

/** Every reported type with its confidence, most confident first, e.g. "Walking (80%)"; types with no confidence are left out. */
@Composable
fun ActivityEstimate.confidenceTexts(): List<String> =
    confidences.entries.filter { it.value > 0 }.sortedByDescending { it.value }
        .map { (type, confidence) -> stringResource(R.string.activity_estimate, stringResource(type.label()), confidence) }
