package com.bagelorb.dudepark.domain.parkings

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
import com.bagelorb.dudepark.domain.pins.place
import com.bagelorb.dudepark.domain.pins.standsAt
import java.time.Duration

/** A stored pin as a parking; none if nothing [stood][ParkPin.stood] there. */
internal fun ParkPin.toParking(): Parking? {
    if (!stood) return null
    return Parking(
        ParkingSource.Pin(id), timeMillis, standsAt, transport, leftMillis = removal?.atMillis, vehicle = vehicle, note = note,
    )
}

internal fun ParkingMark.toParking() =
    Parking(ParkingSource.Mark(id), timeMillis, Place(latitude, longitude, accuracyMeters), transport = null, note = note)

/**
 * Every place in the track of [points] and the [pieces] between them where a drive or a bicycle ride may have ended, oldest first: it
 * goes over into something else there, or into a recording gap, or it stands still for [ParkPinRules.minStop], or the track ends with a
 * stop. That is more than the trips that get a pin, which is the point: a short ride or a gap in a garage can be the parking that the pin
 * missed.
 */
fun rideEnds(points: List<TrackPoint>, pieces: List<TrackPiece>, rules: ParkPinRules): List<Parking> =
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
        Parking(
            ParkingSource.RideEnd(transport, time.toEpochMilli(), place), time.toEpochMilli(), place, transport,
            stayed = Duration.between(time, points[lastNear].endTime),
        )
    }

private fun transportOf(activityClass: ActivityClass): Transport? = Transport.entries.firstOrNull { it.activityClass == activityClass }

/**
 * Where it may be instead of at the [shown] parkings, the newest first: the tracked vehicles that are parked, whatever the age of their
 * pins, parked guesses since [guessesSinceMillis], and since [sinceMillis] the marks, other pins and [rides], and where a trip took a
 * tracked vehicle: it can still be where it stood for days, when that trip was by bus. Parkings within [ParkPinRules.nearMeters] are one
 * place, for which the user's word goes before a pin and a pin before a ride, unless the ride came back after the pin was left. A ride
 * whose pin the user has removed is not offered again.
 */
fun otherParkings(
    shown: List<Parking>,
    pins: List<ParkPin>,
    marks: List<ParkingMark>,
    rides: List<Parking>,
    rules: ParkPinRules,
    sinceMillis: Long,
    guessesSinceMillis: Long,
): List<Parking> {
    val refused = pins.filter { it.removal?.by == PinRemoval.By.USER }
    val ends = rides.filterNot { ride -> refused.any { it.isEndOf(ride, rules) } }
    val takenLately = pins.filter { it.trackedVehicle != null && it.wasTakenSince(sinceMillis) }.map { ParkingSource.Pin(it.id) }
    val byTrust = marks.asParkings() +
        pins.mapNotNull { it.toParking() }.filterNot { pin -> ends.any { it.isBackAt(pin, rules) } }.newestFirst() +
        ends.newestFirst()
    val others = mutableListOf<Parking>()
    byTrust.forEach { parking ->
        val isStillThere = parking.source is ParkingSource.Pin && parking.leftMillis == null && !hasMovedOn(parking, pins)
        val canBeOlder = isStillThere && (!parking.isGuess || parking.timeMillis >= guessesSinceMillis)
        val isRecent = canBeOlder || parking.timeMillis >= sinceMillis || parking.source in takenLately
        if (isRecent && (shown + others).none { it.isNear(parking, rules.nearMeters) }) others += parking
    }
    return others.newestFirst()
}

/** Whether the vehicle at [parking] is tracked and stood somewhere else since. */
private fun hasMovedOn(parking: Parking, pins: List<ParkPin>): Boolean = parking.vehicle?.takeIf { it.isTracked }
    ?.let { lastPinOf(pins, it.id) }.let { last -> last != null && parking.source != ParkingSource.Pin(last.id) }

/** Whether this ride came to where something had left from the [pin] before. */
private fun Parking.isBackAt(pin: Parking, rules: ParkPinRules): Boolean =
    pin.leftMillis != null && timeMillis > pin.leftMillis && transport == pin.transport && isNear(pin, rules.nearMeters)

private fun ParkPin.wasTakenSince(sinceMillis: Long): Boolean =
    removal?.let { it.by == PinRemoval.By.TRIP && it.atMillis >= sinceMillis } == true

private fun ParkPin.isEndOf(ride: Parking, rules: ParkPinRules): Boolean = transport == ride.transport &&
    Math.abs(timeMillis - ride.timeMillis) < rules.minStop.toMillis() &&
    metersBetween(foundAt, ride.place) <= rules.nearMeters

/** Every parking that was ever set, by the app or by the user, the newest first; a place marked twice for the same moment counts once. */
fun parkingHistory(pins: List<ParkPin>, marks: List<ParkingMark>): List<Parking> {
    val pinned = pins.mapNotNull { it.toParking() }
    return (marks.asParkings() + pinned).newestFirst()
}

/** The newest first; of a place marked twice for the same moment only the mark made last. */
private fun List<ParkingMark>.asParkings(): List<Parking> = sortedByDescending { it.createdMillis }
    .map { it.toParking() }.distinctBy { Triple(it.timeMillis, it.place.latitude, it.place.longitude) }
    .newestFirst()

private fun List<Parking>.newestFirst() = sortedByDescending { it.timeMillis }
