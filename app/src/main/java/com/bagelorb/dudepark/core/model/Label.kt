package com.bagelorb.dudepark.core.model

/** What the user says a labelled period was: the activity classes without Unknown. */
enum class LabelClass { VEHICLE, BICYCLE, ON_FOOT, STILL }

/**
 * Ground truth: the period `[startMillis, endMillis)` (epoch millis) was [labelClass]. Labels never overlap and none is shorter than
 * 10 s (docs/specs/labels-and-dashboard.md). [id] is the database id; [note] is null when there is none.
 */
data class Label(
    val id: Long,
    val startMillis: Long,
    val endMillis: Long,
    val labelClass: LabelClass,
    val note: String?,
    val createdMillis: Long,
    val updatedMillis: Long,
) {
    val lengthMillis: Long get() = endMillis - startMillis
}

/** A moment and place where the user parked a vehicle. [id] is the database id. */
data class ParkingMark(
    val id: Long,
    val timeMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val note: String?,
    val createdMillis: Long,
)
