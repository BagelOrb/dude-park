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

/** From when on places are offered: [millis], but parked guesses already from [guessesMillis] on. */
data class OfferedSince(val millis: Long, val guessesMillis: Long)

/**
 * Where it may be instead of at the [shown] parking, the newest first: the tracked vehicles that are parked, whatever the age of their
 * pins, parked guesses, the marks, other pins and [rides], as far as they are [since] then, and where a trip took a tracked vehicle: it
 * can still be where it stood for days, when that trip was by bus. Parkings within [ParkPinRules.nearMeters] are one place, for which
 * the user's word goes before a pin and a pin before a ride, unless the ride came back after the pin was left. A ride whose pin the user
 * has removed is not offered again. Neither is what is [known] to be of something else, such as the other tracked vehicles; but what
 * else came to where one of those stands is, as two can stand side by side.
 */
fun otherParkings(
    shown: Parking?,
    known: List<Parking>,
    pins: List<ParkPin>,
    marks: List<ParkingMark>,
    rides: List<Parking>,
    rules: ParkPinRules,
    since: OfferedSince,
): List<Parking> {
    val refused = pins.filter { it.removal?.by == PinRemoval.By.USER }
    val ends = rides.filterNot { ride -> refused.any { it.isEndOf(ride, rules) } }
    val takenLately = pins.filter { it.trackedVehicle != null && it.wasTakenSince(since.millis) }.map { ParkingSource.Pin(it.id) }
    val byTrust = marks.asParkings() +
        pins.mapNotNull { it.toParking() }.filterNot { pin -> ends.any { it.isBackAt(pin, rules) } }.newestFirst() +
        ends.newestFirst()
    val others = mutableListOf<Parking>()
    byTrust.forEach { parking ->
        val isStillThere = parking.source is ParkingSource.Pin && parking.leftMillis == null && !hasMovedOn(parking, pins)
        val canBeOlder = isStillThere && (!parking.isGuess || parking.timeMillis >= since.guessesMillis)
        val isRecent = canBeOlder || parking.timeMillis >= since.millis || parking.source in takenLately
        val isTaken = (others + listOfNotNull(shown)).any { it.isNear(parking, rules.nearMeters) }
        if (isRecent && !isTaken && known.none { it.isSameAs(parking, pins, rules) }) others += parking
    }
    return others.newestFirst()
}

/**
 * Whether the [other] parking tells nothing but that what is here was here: it is this one, or one or the ride of the same vehicle, as far
 * as the [pins] tell, in the same place.
 */
private fun Parking.isSameAs(other: Parking, pins: List<ParkPin>, rules: ParkPinRules): Boolean {
    if (source == other.source) return true
    if (!isNear(other, rules.nearMeters)) return false
    val id = vehicle?.id ?: return other.source is ParkingSource.Mark
    return other.vehicle?.id == id ||
        (other.source is ParkingSource.RideEnd && pins.any { it.vehicle?.id == id && it.isEndOf(other, rules) })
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
