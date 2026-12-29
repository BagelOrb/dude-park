package com.bagelorb.dudepark.domain.spots

import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.Trip
import com.bagelorb.dudepark.domain.pins.metersBetween
import com.bagelorb.dudepark.domain.pins.place
import java.time.Duration

/** The trip that brought something to a spot: when it was, its [way] from start to end and how long that is. */
data class LastTrip(val startMillis: Long, val endMillis: Long, val way: List<Place>) {
    val meters: Double get() = way.zipWithNext(::metersBetween).sum()
}

/**
 * The one of the [trips] that ended at [spot], with the [points] of the track it was read from; null when none did. Its end can have
 * moved a little since the spot was set, by less than [tolerance].
 */
fun lastTripTo(spot: ParkingSpot, trips: List<Trip>, points: List<TrackPoint>, tolerance: Duration): LastTrip? {
    val trip = trips.filter { it.transport == spot.transport && Math.abs(it.endMillis - spot.timeMillis) < tolerance.toMillis() }
        .minByOrNull { Math.abs(it.endMillis - spot.timeMillis) } ?: return null
    val ridden = points.filter { it.endTime.toEpochMilli() >= trip.startMillis && it.time.toEpochMilli() <= trip.endMillis }
    return LastTrip(trip.startMillis, trip.endMillis, ridden.map { it.place() })
}
