package com.bagelorb.dudepark.core.model

/** What can be parked: the activity classes that leave something behind. The database stores the names. */
enum class Transport(val activityClass: ActivityClass) {
    VEHICLE(ActivityClass.VEHICLE),
    BICYCLE(ActivityClass.BICYCLE),
}

/**
 * Where the app thinks a [transport] was left at [timeMillis]: the end of a trip. [removal] is null while it is parked there. [id] is
 * the database id, 0 before it is stored.
 */
data class ParkPin(
    val id: Long,
    val timeMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val transport: Transport,
    val createdMillis: Long,
    val removal: PinRemoval? = null,
    /** Which car or bicycle stands here; null while the user has said nothing about it. */
    val vehicle: Vehicle? = null,
) {
    /**
     * Whether something stood here, as far as is known. Not when the user removed the pin, as they said so, and not when the keeper took
     * it back because its trip turned out to be none: such a removal is not of a later time than the pin.
     */
    val stood: Boolean
        get() = removal.let { it == null || (it.by == PinRemoval.By.TRIP && it.atMillis > timeMillis) }
}

/**
 * What took a pin away. One by the user is final. One by a trip is of the trip's own time and is taken back when the track, as it
 * grows, turns out to hold no such trip.
 */
data class PinRemoval(val atMillis: Long, val by: By) {
    /** The database stores the names. */
    enum class By { TRIP, USER }
}
