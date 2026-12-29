package com.bagelorb.dudepark.core.spots

import com.bagelorb.dudepark.core.data.OwnData
import com.bagelorb.dudepark.core.data.ParkPinRepository
import com.bagelorb.dudepark.core.data.VehicleRepository
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.parkPinRulesOf
import com.bagelorb.dudepark.core.track.AnalysedTrack
import com.bagelorb.dudepark.core.track.analyseTrack
import com.bagelorb.dudepark.core.track.readTrackLog
import com.bagelorb.dudepark.core.track.tuningOf
import com.bagelorb.dudepark.domain.pins.lastPinOf
import com.bagelorb.dudepark.domain.pins.tripsOf
import com.bagelorb.dudepark.domain.spots.CurrentSpots
import com.bagelorb.dudepark.domain.spots.LastTrip
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
import com.bagelorb.dudepark.domain.spots.currentSpots
import com.bagelorb.dudepark.domain.spots.lastTripTo
import com.bagelorb.dudepark.domain.spots.otherSpots
import com.bagelorb.dudepark.domain.spots.rideEnds
import com.bagelorb.dudepark.domain.spots.spotHistory
import com.bagelorb.dudepark.domain.spots.tripFrom
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.withContext

/**
 * The parking spots in my [own] data, for the screens that answer "where did I park?". What is parked now follows from the stored
 * [parkPins] and parking marks alone, so it is there at once; the log is only analysed for the other places and for a spot's
 * trip. An opened export and the time range of the raw data change nothing here.
 */
class SpotFinder(
    private val own: OwnData,
    private val parkPins: ParkPinRepository,
    private val vehicles: VehicleRepository,
    private val clock: Clock,
    private val dispatcher: CoroutineDispatcher,
) {
    private val marks = own.parkingMarks.observeBetween(ALWAYS)

    val current: Flow<CurrentSpots> =
        combine(parkPins.observeAll(), marks, vehicles.observeAll(), own.settings.settings) { pins, marks, vehicles, settings ->
            currentSpots(pins, marks, vehicles, parkPinRulesOf(settings).nearMeters, settings[SettingKeys.PINS_SHOW_GUESSES])
        }.distinctUntilChanged()

    /** Every spot ever set, the newest first. */
    val history: Flow<List<ParkingSpot>> = combine(parkPins.observeAll(), marks, ::spotHistory).distinctUntilChanged()

    /**
     * Where it may be instead of at the [shown] spots, the newest first: what happened in the `pins.candidateHours` before now. The
     * log is analysed once per collection; pins and marks are followed.
     */
    fun others(shown: List<ParkingSpot>): Flow<List<ParkingSpot>> = flow {
        val settings = own.settings.settings.value
        val rules = parkPinRulesOf(settings)
        val since = clock.instant().minus(Duration.ofHours(settings[SettingKeys.PINS_CANDIDATE_HOURS].toLong())).toEpochMilli()
        val guessesSince = clock.instant().minus(Duration.ofDays(settings[SettingKeys.PINS_GUESS_DAYS].toLong())).toEpochMilli()
        val track = analyse(TimeWindow(since, null), settings)
        val rides = rideEnds(track.points.map { it.point }, track.pieces, rules)
        val others = combine(parkPins.observeAll(), marks) { pins, marks ->
            otherSpots(shown, pins, marks, rides, rules, since, guessesSince)
        }
        others.distinctUntilChanged().collect { emit(it) }
    }.flowOn(dispatcher)

    /** The spot known from [source] as it is now; null when it is gone. A ride's end is never stored and always there. */
    fun spot(source: SpotSource): Flow<ParkingSpot?> = when (source) {
        is SpotSource.RideEnd -> flow { emit(ParkingSpot(source, source.timeMillis, source.place, source.transport)) }
        else -> history.map { spots -> spots.firstOrNull { it.source == source } }.distinctUntilChanged()
    }

    /**
     * The trip to tell about at [spot]: the one its vehicle has made since, up to the newest loc, when it left from here and stood nowhere
     * else after that, or else the [lastTrip]. While that trip can go on, in the `pins.catchUpHours` after it left, each new loc
     * has the log read again, but never while it is being read.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun trip(spot: ParkingSpot): Flow<LastTrip?> = isLastOfVehicle(spot).flatMapLatest { isLast ->
        val left = spot.leftMillis?.takeIf { isLast } ?: return@flatMapLatest flow { emit(lastTrip(spot)) }
        val until = Instant.ofEpochMilli(left) + Duration.ofHours(own.settings.settings.value[SettingKeys.PINS_CATCH_UP_HOURS].toLong())
        val window = TimeWindow(left - parkPinRulesOf(own.settings.settings.value).lookback.toMillis(), until.toEpochMilli())
        var before: List<LastTrip?>? = null // stays the same, so it is looked up once at most
        own.locs.observeLatest().distinctUntilChanged().conflate().transformWhile {
            emit(tripSince(spot, window) ?: (before ?: listOf(lastTrip(spot)).also { before = it }).single())
            clock.instant() < until
        }
    }.distinctUntilChanged()

    private fun isLastOfVehicle(spot: ParkingSpot): Flow<Boolean> = parkPins.observeAll().map { pins ->
        val pin = pins.firstOrNull { SpotSource.Pin(it.id) == spot.source }
        pin != null && pin.vehicle?.let { lastPinOf(pins, it.id) }?.id == pin.id
    }.distinctUntilChanged()

    /** The trip that left from [spot], in what the log has in [window]. */
    private suspend fun tripSince(spot: ParkingSpot, window: TimeWindow): LastTrip? = withContext(dispatcher) {
        val settings = own.settings.settings.value
        val rules = parkPinRulesOf(settings)
        val track = analyse(window, settings)
        tripFrom(spot, tripsOf(track.ridden(), rules, now = clock.instant()), track.points.map { it.point }, rules.minStop)
    }

    /**
     * The trip that ended at [spot], read from the log as the pins are; null when it holds none, as for a spot set by hand. It is looked
     * for in the `pins.catchUpHours` before the spot.
     */
    suspend fun lastTrip(spot: ParkingSpot): LastTrip? = withContext(dispatcher) {
        if (spot.transport == null) return@withContext null
        val settings = own.settings.settings.value
        val rules = parkPinRulesOf(settings)
        val from = spot.timeMillis - Duration.ofHours(settings[SettingKeys.PINS_CATCH_UP_HOURS].toLong()).toMillis()
        // On to where the trip is known to have ended, and a stop further, as its end can have moved.
        val to = spot.timeMillis + rules.minStop.multipliedBy(2).toMillis()
        val track = analyse(TimeWindow(from, to), settings)
        val trips = tripsOf(track.ridden(), rules, Instant.ofEpochMilli(to), closed = true)
        lastTripTo(spot, trips, track.points.map { it.point }, rules.minStop)
    }

    private suspend fun analyse(window: TimeWindow, settings: Settings): AnalysedTrack {
        // Stops are merged as for the pins, whatever the raw map shows.
        val tuning = tuningOf(settings).copy(mergeStationary = true)
        val log = readTrackLog(own, window, tuning)
        val context = currentCoroutineContext()
        return analyseTrack(log, tuning, checkCancelled = { context.ensureActive() })
    }

    private companion object {
        val ALWAYS = TimeWindow(null, null)
    }
}
