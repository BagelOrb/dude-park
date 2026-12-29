package com.bagelorb.dudepark.domain.parkings

import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.Trip
import com.bagelorb.dudepark.domain.pins.metersBetween
import com.bagelorb.dudepark.domain.pins.place
import java.time.Duration

/**
 * The trip that brought something to a parking, or that took it away from there: when it was, its [way] from start to end and how long that
 * is. While it [isUnderWay] the end is where it has got to.
 */
data class LastTrip(val startMillis: Long, val endMillis: Long, val way: List<Place>, val isUnderWay: Boolean = false) {
    val meters: Double get() = way.zipWithNext(::metersBetween).sum()
}

/**
 * The one of the [trips] that ended at [parking], with the [points] of the track it was read from; null when none did. Its end can have
 * moved a little since the parking was set, by less than [tolerance].
 */
fun lastTripTo(parking: Parking, trips: List<Trip>, points: List<TrackPoint>, tolerance: Duration): LastTrip? {
    val trip = trips.filter { it.transport == parking.transport && Math.abs(it.endMillis - parking.timeMillis) < tolerance.toMillis() }
        .minByOrNull { Math.abs(it.endMillis - parking.timeMillis) } ?: return null
    val ridden = points.filter { it.endTime.toEpochMilli() >= trip.startMillis && it.time.toEpochMilli() <= trip.endMillis }
    return LastTrip(trip.startMillis, trip.endMillis, ridden.map { it.place() })
}

/**
 * The one of the [trips] that took what stood at [parking] away, from there to its end, or to the last of the [points] while it goes on;
 * null when none did. Its start can have moved a little since then, by less than [tolerance].
 */
fun tripFrom(parking: Parking, trips: List<Trip>, points: List<TrackPoint>, tolerance: Duration): LastTrip? {
    val leftMillis = parking.leftMillis ?: return null
    val trip = trips.lastOrNull {
        // Set where the tracking was stopped on the way, after which the trip went on.
        val isOnTheWay = parking.timeMillis > it.startMillis && parking.timeMillis < it.endMillis && leftMillis <= it.endMillis
        // Not a trip that ended here: it can have taken what stood here as well.
        val isLeft = Math.abs(it.startMillis - leftMillis) < tolerance.toMillis()
        it.transport == parking.transport && (isLeft || isOnTheWay)
    } ?: return null
    val startMillis = maxOf(trip.startMillis, parking.timeMillis)
    val ridden = points.filter {
        it.endTime.toEpochMilli() > startMillis && (!trip.ended || it.time.toEpochMilli() <= trip.endMillis)
    }
    val endMillis = if (trip.ended) trip.endMillis else maxOf(trip.endMillis, points.last().endTime.toEpochMilli())
    return LastTrip(startMillis, endMillis, listOf(parking.place) + ridden.map { it.place() }, isUnderWay = !trip.ended)
}
