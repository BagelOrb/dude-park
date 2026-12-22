package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.domain.detection.TrackPiece
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.detection.distanceMeters
import java.time.Duration
import java.time.Instant

/** What decides the trips and the pins they leave (docs/specs/park-pins.md). */
data class ParkPinRules(
    /** A trip must get this far from its start to count. */
    val minTripMeters: Double,
    /** Within this distance a pin and a trip's start are the same place. */
    val nearMeters: Double,
    /** Being without the transport for this long ends a trip. */
    val minStop: Duration,
    /** The longest time between two locs that is not a recording gap. */
    val maxGap: Duration,
    /** The longest recording gap a trip can go on through. */
    val maxBridgeGap: Duration,
    /** An ordinary walking pace. */
    val walkingMetersPerMinute: Double,
)

data class Place(val latitude: Double, val longitude: Double)

/** One drive or ride. [start] is null when the log was cut there, so where it began is unknown; [ended] is false while it may go on. */
data class Trip(
    val transport: Transport,
    val start: Place?,
    val startMillis: Long,
    val end: Place,
    val endMillis: Long,
    val ended: Boolean,
)

/**
 * The trips in a track of [points] in time order with the [pieces] between them, oldest first. [now] ends a trip that has gone on for no
 * [ParkPinRules.minStop], and so does [closed] (tracking stopped). [cutAtStart]: the log goes on before the first point.
 */
fun tripsOf(
    points: List<TrackPoint>,
    pieces: List<TrackPiece>,
    rules: ParkPinRules,
    now: Instant,
    closed: Boolean = false,
    cutAtStart: Boolean = false,
): List<Trip> {
    val track = TripTrack(points, pieces, rules)
    val runs = Transport.entries.associateWith(track::runsOf)
    return runs.flatMap { (transport, own) ->
        val others = runs.filterKeys { it != transport }.values.flatten()
        own.filter { run -> track.isTrip(run) && others.none { track.contains(it, run) } }.map { run ->
            val from = track.startOf(run)
            val to = track.endOf(run)
            Trip(
                transport,
                start = if (cutAtStart && from == 0) null else track.place(from),
                startMillis = points[from].endTime.toEpochMilli(),
                end = track.place(to),
                endMillis = points[to].time.toEpochMilli(),
                ended = closed || run != own.last() || Duration.between(points[run.last].time, now) >= rules.minStop,
            )
        }
    }.sortedBy { it.startMillis }
}

/**
 * [since], or the start of the earliest run of transport that went on after it: what happened from there on may still turn out
 * otherwise. It counts runs that are too short to be a trip so far.
 */
fun unsettledSince(points: List<TrackPoint>, pieces: List<TrackPiece>, rules: ParkPinRules, since: Instant): Instant {
    val track = TripTrack(points, pieces, rules)
    val starts = Transport.entries.flatMap(track::runsOf).filter { points[it.last].time > since }.map { points[track.startOf(it)].endTime }
    return (starts + since).min()
}

/** A run is the points from the start of its first leg to the end of its last one. */
private class TripTrack(private val points: List<TrackPoint>, private val pieces: List<TrackPiece>, private val rules: ParkPinRules) {
    fun runsOf(transport: Transport): List<IntRange> {
        val runs = mutableListOf<IntRange>()
        pieces.forEachIndexed { leg, piece ->
            if (piece.activityClass != transport.activityClass) return@forEachIndexed
            val last = runs.lastOrNull()
            if (last != null && goesOn(last.last, leg)) {
                runs[runs.lastIndex] = last.first..leg + 1
            } else {
                runs += leg..leg + 1
            }
        }
        return runs
    }

    /** Whether the trip that reached the point [from] is the one that leaves [to]: less than a stop between, rides through a gap aside. */
    private fun goesOn(from: Int, to: Int): Boolean {
        val riding = (from until to).filter(::isUnrecordedRide).fold(Duration.ZERO) { sum, piece -> sum + length(piece) }
        return Duration.between(points[from].time, points[to].endTime) - riding < rules.minStop
    }

    private fun isUnrecordedRide(piece: Int): Boolean =
        length(piece) > rules.maxGap && length(piece) <= rules.maxBridgeGap && meters(piece, piece + 1) > rules.nearMeters

    private fun length(piece: Int): Duration = Duration.between(points[piece].endTime, points[piece + 1].time)

    /** Whether the [run] got far enough from where it began. */
    fun isTrip(run: IntRange): Boolean {
        val from = startOf(run)
        return (from..endOf(run)).any { meters(from, it) >= rules.minTripMeters }
    }

    fun contains(outer: IntRange, inner: IntRange): Boolean = outer.first < inner.first && inner.last < outer.last

    /** The point the [run] left from: back over the pieces before its first leg that its class was too late for, or on over a walk. */
    fun startOf(run: IntRange): Int {
        var at = run.first
        while (at > 0 && points[at] is TrackPoint.Single && lags(at - 1, isNext = at == run.first)) {
            if (Duration.between(points[at - 1].endTime, points[run.first].endTime) > rules.minStop) break
            at--
        }
        val limit = at
        while (at + 1 < run.last && isWalk(at) && Duration.between(points[limit].endTime, points[at + 1].time) <= rules.minStop) at++
        return at
    }

    /** The point the [run] arrived at: on over the pieces after its last leg that have no class of their own yet, or back over a walk. */
    fun endOf(run: IntRange): Int {
        var at = run.last
        while (at < pieces.size && points[at] is TrackPoint.Single && lags(at, isNext = at == run.last)) {
            if (Duration.between(points[run.last].time, points[at + 1].time) > rules.minStop) break
            at++
        }
        val limit = at
        while (at - 1 > run.first && isWalk(at - 1) && Duration.between(points[at - 1].endTime, points[limit].time) <= rules.minStop) at--
        return at
    }

    /** Whether [piece] is at walking pace: a walk to or from the transport can be in one Move with the ride, and so in its class. */
    private fun isWalk(piece: Int): Boolean =
        length(piece) <= rules.maxGap &&
            meters(piece, piece + 1) <= BRISK * rules.walkingMetersPerMinute * length(piece).toMillis() / 60_000

    /** Whether [piece] can belong to the trip beside it: moving, but classed Still or Unknown, or the step between the trip and a Move. */
    private fun lags(piece: Int, isNext: Boolean): Boolean {
        val unclear = pieces[piece].activityClass == ActivityClass.STILL || pieces[piece].activityClass == ActivityClass.UNKNOWN
        return length(piece) <= rules.maxGap && (unclear || (isNext && pieces[piece].move == null))
    }

    fun place(point: Int): Place = when (val at = points[point]) {
        is TrackPoint.Single -> Place(at.loc.latitude, at.loc.longitude)
        is TrackPoint.Stationary -> Place(at.latitude, at.longitude)
    }

    private fun meters(a: Int, b: Int): Double = metersBetween(place(a), place(b))

    private companion object {
        /** Up to this times the ordinary pace is still a walk: a brisk one, or the error of two locs. */
        const val BRISK = 1.5
    }
}

internal fun metersBetween(a: Place, b: Place): Double = distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)
