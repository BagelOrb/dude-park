package com.bagelorb.dudepark.core.model

/** What can be parked: the activity classes that leave something behind. The database stores the names. */
enum class Transport(val activityClass: ActivityClass) {
    VEHICLE(ActivityClass.VEHICLE),
    BICYCLE(ActivityClass.BICYCLE),
}

/**
 * Where the app thinks a [transport] was left at [timeMillis]: the end of a trip. [removedMillis] is when a next trip or the user
 * took the pin away, null while it is parked there. [id] is the database id, 0 before it is stored.
 */
data class ParkPin(
    val id: Long,
    val timeMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val transport: Transport,
    val createdMillis: Long,
    val removedMillis: Long? = null,
)
