package com.bagelorb.dudepark.domain.spots

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.domain.detection.TrackPiece
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.pins.ParkPinRules
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.foundAt
import com.bagelorb.dudepark.domain.pins.lastPinOf
import com.bagelorb.dudepark.domain.pins.metersBetween
import com.bagelorb.dudepark.domain.pins.standsAt
import java.time.Duration

/** A stored pin as a spot; none if nothing [stood][ParkPin.stood] there. */
internal fun ParkPin.toSpot(): ParkingSpot? {
    if (!stood) return null
    return ParkingSpot(SpotSource.Pin(id), timeMillis, standsAt, transport, leftMillis = removal?.atMillis, vehicle = vehicle, note = note)
}

internal fun ParkingMark.toSpot() =
    ParkingSpot(SpotSource.Mark(id), timeMillis, Place(latitude, longitude), transport = null, note = note)

/**
 * Every place in the track of [points] and the [pieces] between them where a drive or a bicycle ride may have ended, oldest first: it
 * goes over into something else there, or into a recording gap, or it stands still for [ParkPinRules.minStop], or the track ends with a
 * stop. That is more than the trips that get a pin, which is the point: a short ride or a gap in a garage can be the spot that the pin
 * missed.
 */
fun rideEnds(points: List<TrackPoint>, pieces: List<TrackPiece>, rules: ParkPinRules): List<ParkingSpot> =
    pieces.mapIndexedNotNull { index, piece ->
        val transport = piece.activityClass?.let(::transportOf) ?: return@mapIndexedNotNull null
        val at = index + 1
        val next = pieces.getOrNull(at)
        val isStop = points[at] is TrackPoint.Stationary
        val stood = Duration.between(points[at].time, points[at].endTime)
        val ridesOn = if (next == null) !isStop else next.activityClass == piece.activityClass && stood < rules.minStop
        if (ridesOn) return@mapIndexedNotNull null
        val place = points[at].place()
        val lastNear = (at until points.size).takeWhile { metersBetween(place, points[it].place()) <= rules.nearMeters }.last()
        val time = points[at].time
        ParkingSpot(
            SpotSource.RideEnd(transport, time.toEpochMilli(), place), time.toEpochMilli(), place, transport,
            stayed = Duration.between(time, points[lastNear].endTime),
        )
    }

private fun transportOf(activityClass: ActivityClass): Transport? = Transport.entries.firstOrNull { it.activityClass == activityClass }

internal fun TrackPoint.place(): Place = when (this) {
    is TrackPoint.Single -> Place(loc.latitude, loc.longitude)
    is TrackPoint.Stationary -> Place(latitude, longitude)
}

/**
 * Where it may be instead of at the [shown] spots, the newest first: the tracked vehicles that are parked, whatever the age of their
 * pins, parked guesses since [guessesSinceMillis], and since [sinceMillis] the marks, other pins and [rides], and where a trip took a
 * tracked vehicle: it can still be where it stood for days, when that trip was by bus. Spots within [ParkPinRules.nearMeters] are one
 * place, for which the user's word goes before a pin and a pin before a ride, unless the ride came back after the pin was left. A ride
 * whose pin the user has removed is not offered again.
 */
fun otherSpots(
    shown: List<ParkingSpot>,
    pins: List<ParkPin>,
    marks: List<ParkingMark>,
    rides: List<ParkingSpot>,
    rules: ParkPinRules,
    sinceMillis: Long,
    guessesSinceMillis: Long,
): List<ParkingSpot> {
    val refused = pins.filter { it.removal?.by == PinRemoval.By.USER }
    val ends = rides.filterNot { ride -> refused.any { it.isEndOf(ride, rules) } }
    val takenLately = pins.filter { it.trackedVehicle != null && it.wasTakenSince(sinceMillis) }.map { SpotSource.Pin(it.id) }
    val byTrust = marks.asSpots() +
        pins.mapNotNull { it.toSpot() }.filterNot { pin -> ends.any { it.isBackAt(pin, rules) } }.newestFirst() +
        ends.newestFirst()
    val others = mutableListOf<ParkingSpot>()
    byTrust.forEach { spot ->
        val isStillThere = spot.source is SpotSource.Pin && spot.leftMillis == null && !hasMovedOn(spot, pins)
        val canBeOlder = isStillThere && (!spot.isGuess || spot.timeMillis >= guessesSinceMillis)
        val isRecent = canBeOlder || spot.timeMillis >= sinceMillis || spot.source in takenLately
        if (isRecent && (shown + others).none { it.isNear(spot, rules.nearMeters) }) others += spot
    }
    return others.newestFirst()
}

/** Whether the vehicle at [spot] is tracked and stood somewhere else since. */
private fun hasMovedOn(spot: ParkingSpot, pins: List<ParkPin>): Boolean = spot.vehicle?.takeIf { it.isTracked }
    ?.let { lastPinOf(pins, it.id) }.let { last -> last != null && spot.source != SpotSource.Pin(last.id) }

/** Whether this ride came to where something had left from the [pin] before. */
private fun ParkingSpot.isBackAt(pin: ParkingSpot, rules: ParkPinRules): Boolean =
    pin.leftMillis != null && timeMillis > pin.leftMillis && transport == pin.transport && isNear(pin, rules.nearMeters)

private fun ParkPin.wasTakenSince(sinceMillis: Long): Boolean =
    removal?.let { it.by == PinRemoval.By.TRIP && it.atMillis >= sinceMillis } == true

private fun ParkPin.isEndOf(ride: ParkingSpot, rules: ParkPinRules): Boolean = transport == ride.transport &&
    Math.abs(timeMillis - ride.timeMillis) < rules.minStop.toMillis() &&
    metersBetween(foundAt, ride.place) <= rules.nearMeters

/** Every spot that was ever set, by the app or by the user, the newest first; a place marked twice for the same moment counts once. */
fun spotHistory(pins: List<ParkPin>, marks: List<ParkingMark>): List<ParkingSpot> {
    val pinned = pins.mapNotNull { it.toSpot() }
    return (marks.asSpots() + pinned).newestFirst()
}

/** The newest first; of a place marked twice for the same moment only the mark made last. */
private fun List<ParkingMark>.asSpots(): List<ParkingSpot> = sortedByDescending { it.createdMillis }
    .map { it.toSpot() }.distinctBy { it.timeMillis to it.place }
    .newestFirst()

private fun List<ParkingSpot>.newestFirst() = sortedByDescending { it.timeMillis }
