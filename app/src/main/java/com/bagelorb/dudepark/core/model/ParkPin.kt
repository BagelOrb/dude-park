package com.bagelorb.dudepark.core.model

/** A place on the map, in degrees, and how accurate it is, as of a loc; null when that is not known. */
data class LatLon(val latitude: Double, val longitude: Double, val accuracyMeters: Float? = null)

/**
 * The activity classes that leave something behind, so which trips take a pin: no kind of vehicle that the user is to choose from. The
 * database stores the names.
 */
enum class Transport(val activityClass: ActivityClass) {
    VEHICLE(ActivityClass.VEHICLE),
    BICYCLE(ActivityClass.BICYCLE),
}

/**
 * Where a [transport] was left at [timeMillis]: where the app found the end of a trip, or where the user [set][isSet] it. [removal] is
 * null while it is parked there. [id] is the database id, 0 before it is stored.
 */
data class ParkPin(
    val id: Long,
    val timeMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val transport: Transport,
    val createdMillis: Long,
    val removal: PinRemoval? = null,
    /** Which vehicle stands here, the same one on all its parkings; null only until the app has worked that out. */
    val vehicle: Vehicle? = null,
    /** When a trip left that the app thought was this one's, and the user said it wasn't; null otherwise. */
    val keptMillis: Long? = null,
    /** When the user last said that it still stands here, so that no trip from before has taken it; null otherwise. */
    val saidMillis: Long? = null,
    /** Where the user put it, when that is not quite where the app had found it. */
    val movedTo: LatLon? = null,
    val note: String? = null,
    /** Whether there is a photo of how it stands. */
    val hasPhoto: Boolean = false,
    /** Whether the user said that it stands here, so that no trip has to end here for it to stay. */
    val isSet: Boolean = false,
    /** How accurate [latitude] and [longitude] are; null when that is not known. [movedTo] has its own. */
    val accuracyMeters: Float? = null,
    /** When the user last said what the trip that ended here was with; null otherwise. */
    val tripSaidMillis: Long? = null,
) {
    /** The [vehicle] if it is tracked; null for a guess. */
    val trackedVehicle: Vehicle? get() = vehicle?.takeIf { it.isTracked }

    /** When something was last known to stand here before anything took it: as it was parked, or as the user said so later. */
    val seenMillis: Long get() = maxOf(timeMillis, saidMillis ?: timeMillis)

    /** Whether the user has added something to this very parking, which must not get lost. */
    val hasDetails: Boolean get() = movedTo != null || note != null || hasPhoto

    /**
     * Whether something stood here, as far as is known. Not when the user removed the pin, as they said so, and not when the keeper took
     * it back because its trip turned out to be none: such a removal is not of a later time than the pin.
     */
    val stood: Boolean
        get() = removal.let { it == null || (it.by != PinRemoval.By.USER && it.atMillis > timeMillis) }
}

/**
 * What took a pin away. One by the user is final. One by a trip is of the trip's own time and is taken back when the track, as it
 * grows, turns out to hold no such trip. One by a correction is of a trip too, but the user said that it took this pin, so it is final.
 */
data class PinRemoval(val atMillis: Long, val by: By) {
    /** The database stores the names. */
    enum class By { TRIP, USER, CORRECTION }
}
