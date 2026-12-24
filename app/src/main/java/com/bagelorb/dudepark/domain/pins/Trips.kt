package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.domain.detection.TrackMove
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
    /** Up to this pace it can be a walk. */
    val walkMetersPerMinute: Double,
    /** Faster than this, nobody is on foot. */
    val runMetersPerMinute: Double,
)

data class Place(val latitude: Double, val longitude: Double)

/**
 * One drive or ride. [starts] is where it can have begun, the likeliest first: more than one place when it began slowly, and none when
 * the log was cut on the way. [ended] is false while it may go on.
 */
data class Trip(
    val transport: Transport,
    val starts: List<Place>,
    val startMillis: Long,
    val end: Place,
    val endMillis: Long,
    val ended: Boolean,
)

/**
 * What trips are read from: the [points] of a track in time order, the [pieces] between them, and at each point the class of the
 * [estimates] there by itself, which can differ from that of the piece.
 */
class RiddenTrack(val points: List<TrackPoint>, val pieces: List<TrackPiece>, val estimates: List<ActivityClass?>)

/**
 * The trips in [ridden], oldest first. [now] ends a trip that has gone on for no
 * [ParkPinRules.minStop], and so does [closed] (tracking stopped). [cutAtStart]: the log goes on before the first point;
 * a stop there still tells where the trip began.
 */
fun tripsOf(
    ridden: RiddenTrack,
    rules: ParkPinRules,
    now: Instant,
    closed: Boolean = false,
    cutAtStart: Boolean = false,
): List<Trip> {
    val points = ridden.points
    val track = TripTrack(ridden, rules)
    val runs = Transport.entries.associateWith(track::runsOf)
    return runs.flatMap { (transport, own) ->
        val others = runs.filterKeys { it != transport }.values.flatten()
        own.filter { run -> track.isTrip(run) && others.none { track.contains(it, run) } }.map { run ->
            val from = track.startOf(run)
            val to = track.endOf(run)
            Trip(
                transport,
                starts = if (cutAtStart && from == 0 && points[from] is TrackPoint.Single) emptyList() else track.startsOf(run),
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
fun unsettledSince(ridden: RiddenTrack, rules: ParkPinRules, since: Instant): Instant {
    val track = TripTrack(ridden, rules)
    val starts = Transport.entries.flatMap(track::runsOf)
        .filter { ridden.points[it.last].time > since }
        .map { ridden.points[track.startOf(it)].endTime }
    return (starts + since).min()
}

/** A run is the points from the start of its first leg to the end of its last one. */
private class TripTrack(private val ridden: RiddenTrack, private val rules: ParkPinRules) {
    private val points = ridden.points
    private val pieces = ridden.pieces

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

    /** The point the [run] left from: where its class came in too late, before its first leg, and where a walk led to it, after that. */
    fun startOf(run: IntRange): Int {
        val slow = slowStart(run)
        return if (slow.any { it != slow.last && points[it] is TrackPoint.Single && isOnFoot(it) }) slow.last else slow.first
    }

    /**
     * The places the [run] can have left from: a slow beginning can be a walk that no estimate tells of, and the end of a walk to the
     * transport can have been taken for the ride before, which leaves a pin beside that walk.
     */
    fun startsOf(run: IntRange): List<Place> {
        val start = startOf(run)
        val slow = slowStart(run)
        return (listOf(start) + (slow - start) + walkedTo(slow.first, run)).distinct().map(::place)
    }

    /** The points before [from] that were walked over on the way into the Move of the [run]'s first leg. */
    private fun walkedTo(from: Int, run: IntRange): IntRange {
        val move = pieces[run.first].move
        var first = from
        // Measured from when the run left, so a wait at a stop counts.
        val left = points[run.first].endTime
        fun isRecent(point: Int) = Duration.between(points[point].endTime, left) <= rules.minStop
        while (first > 0 && walksInto(move, first - 1) && isRecent(first - 1)) first--
        return first until from
    }

    private fun walksInto(move: TrackMove?, piece: Int): Boolean =
        pieces[piece].activityClass == ActivityClass.ON_FOOT && isSlow(piece) && pieces[piece].move.let { it == null || it == move }

    /** From the earliest point the [run] can have left from, on over what can be a walk to the transport. */
    private fun slowStart(run: IntRange): IntRange {
        var first = run.first
        while (first > 0 && points[first] is TrackPoint.Single && lags(first - 1, isNext = first == run.first)) {
            if (Duration.between(points[first - 1].endTime, points[run.first].endTime) > rules.minStop) break
            first--
        }
        var last = first
        while (last + 1 < run.last && isSlow(last) && isShort(first, last + 1)) last++
        return first..last
    }

    /**
     * The point the [run] arrived at: on over the pieces after its last leg that have no class of their own yet, or back over a walk
     * or run.
     */
    fun endOf(run: IntRange): Int {
        var last = run.last
        while (last < pieces.size && points[last] is TrackPoint.Single && lags(last, isNext = last == run.last)) {
            if (Duration.between(points[run.last].time, points[last + 1].time) > rules.minStop) break
            last++
        }
        var first = last
        while (first - 1 > run.first && isUpTo(rules.runMetersPerMinute, first - 1) && isShort(first - 1, last)) first--
        // A single On foot estimate within a ride is ordinary noise: the walk or run has begun only where no ride estimate follows.
        val onFoot = (first + 1..last).firstOrNull { point ->
            isOnFoot(point) && (point..last).none { later -> Transport.entries.any { it.activityClass == ridden.estimates[later] } }
        }
        // What comes before it is slow driving or parking.
        return onFoot?.minus(1) ?: last
    }

    private fun isShort(from: Int, to: Int): Boolean = Duration.between(points[from].endTime, points[to].time) <= rules.minStop

    /** Whether the estimate at [point] says so. That of a stop is from when it began: it tells how one came there, not how one left. */
    private fun isOnFoot(point: Int): Boolean = ridden.estimates[point] == ActivityClass.ON_FOOT

    /** Whether [piece] can be a walk: one to or from the transport can be in one Move with the ride, and so in its class. */
    private fun isSlow(piece: Int): Boolean = isUpTo(rules.walkMetersPerMinute, piece)

    /** Whether [piece] is no longer than a recording gap and at most at this pace. */
    private fun isUpTo(metersPerMinute: Double, piece: Int): Boolean =
        length(piece) <= rules.maxGap && meters(piece, piece + 1) <= metersPerMinute * length(piece).toMillis() / 60_000

    /**
     * Whether [piece] can belong to the trip beside it: moving, but classed Still, or classed On foot without really being so, or the step
     * between the trip and a Move. At a walking pace On foot can be taken at its word. Faster, it can be a run or a slow ride, so the
     * estimate at its end has to say On foot too; faster than anyone runs, it is not on foot whatever Google says.
     */
    private fun lags(piece: Int, isNext: Boolean): Boolean {
        val activityClass = pieces[piece].activityClass
        val isRun = isUpTo(rules.runMetersPerMinute, piece) && isOnFoot(piece + 1)
        val tooFast = activityClass == ActivityClass.ON_FOOT && !isSlow(piece) && !isRun
        val unclear = activityClass == ActivityClass.STILL || tooFast
        return length(piece) <= rules.maxGap && (unclear || (isNext && pieces[piece].move == null))
    }

    fun place(point: Int): Place = when (val at = points[point]) {
        is TrackPoint.Single -> Place(at.loc.latitude, at.loc.longitude)
        is TrackPoint.Stationary -> Place(at.latitude, at.longitude)
    }

    private fun meters(a: Int, b: Int): Double = metersBetween(place(a), place(b))
}

internal fun metersBetween(a: Place, b: Place): Double = distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)
