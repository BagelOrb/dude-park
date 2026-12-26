package com.bagelorb.dudepark.core.model

/**
 * What the user says about `[startMillis, endMillis)`: it was [activityClass], whatever the classification makes of it. Where two of
 * them overlap, the one made last counts.
 */
data class ClassCorrection(
    val id: Long,
    val startMillis: Long,
    val endMillis: Long,
    val activityClass: ActivityClass,
    val createdMillis: Long,
)
