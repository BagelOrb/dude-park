package com.bagelorb.dudepark.core.model

/** A moment and place where the user parked a vehicle. [id] is the database id. */
data class ParkingMark(
    val id: Long,
    val timeMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val note: String?,
    val createdMillis: Long,
    /** How accurate the place is; null when that is not known. */
    val accuracyMeters: Float? = null,
)
