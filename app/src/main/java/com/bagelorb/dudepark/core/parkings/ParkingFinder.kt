package com.bagelorb.dudepark.core.parkings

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
import com.bagelorb.dudepark.domain.parkings.CurrentParkings
import com.bagelorb.dudepark.domain.parkings.LastTrip
import com.bagelorb.dudepark.domain.parkings.OfferedSince
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.parkings.currentParkings
import com.bagelorb.dudepark.domain.parkings.lastTripTo
import com.bagelorb.dudepark.domain.parkings.otherParkings
import com.bagelorb.dudepark.domain.parkings.parkingHistory
import com.bagelorb.dudepark.domain.parkings.rideEnds
import com.bagelorb.dudepark.domain.parkings.tripFrom
import com.bagelorb.dudepark.domain.pins.lastPinOf
import com.bagelorb.dudepark.domain.pins.tripsOf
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
 * The parkings in my [own] data, for the screens that answer "where did I park?". What is parked now follows from the stored
 * [parkPins] and parking marks alone, so it is there at once; the log is only analysed for the other places and for a parking's
 * trip. An opened export and the time range of the raw data change nothing here.
 */
class ParkingFinder(
    private val own: OwnData,
    private val parkPins: ParkPinRepository,
    private val vehicles: VehicleRepository,
    private val clock: Clock,
    private val dispatcher: CoroutineDispatcher,
) {
    private val marks = own.parkingMarks.observeBetween(ALWAYS)

    val current: Flow<CurrentParkings> =
        combine(parkPins.observeAll(), marks, vehicles.observeAll(), own.settings.settings) { pins, marks, vehicles, settings ->
            currentParkings(pins, marks, vehicles, parkPinRulesOf(settings).nearMeters, settings[SettingKeys.PINS_SHOW_GUESSES])
        }.distinctUntilChanged()

    /** Every parking ever set, the newest first. */
    val history: Flow<List<Parking>> = combine(parkPins.observeAll(), marks, ::parkingHistory).distinctUntilChanged()

    /**
     * Where it may be instead of at the [shown] parking, the newest first: what happened in the `pins.candidateHours` before now, but
     * for what is [known] to be of something else. The log is analysed once per collection; pins and marks are followed.
     */
    fun others(shown: Parking? = null, known: List<Parking> = emptyList()): Flow<List<Parking>> = flow {
        val settings = own.settings.settings.value
        val rules = parkPinRulesOf(settings)
        val since = clock.instant().minus(Duration.ofHours(settings[SettingKeys.PINS_CANDIDATE_HOURS].toLong())).toEpochMilli()
        val guessesSince = clock.instant().minus(Duration.ofDays(settings[SettingKeys.PINS_GUESS_DAYS].toLong())).toEpochMilli()
        val track = analyse(TimeWindow(since, null), settings)
        val rides = rideEnds(track.points.map { it.point }, track.pieces, rules)
        val others = combine(parkPins.observeAll(), marks) { pins, marks ->
            otherParkings(shown, known, pins, marks, rides, rules, OfferedSince(since, guessesSince))
        }
        others.distinctUntilChanged().collect { emit(it) }
    }.flowOn(dispatcher)

    /** The parking known from [source] as it is now; null when it is gone. A ride's end is never stored and always there. */
    fun parking(source: ParkingSource): Flow<Parking?> = when (source) {
        is ParkingSource.RideEnd -> flow { emit(Parking(source, source.timeMillis, source.place, source.transport)) }
        else -> history.map { parkings -> parkings.firstOrNull { it.source == source } }.distinctUntilChanged()
    }

    /**
     * The trip to tell about at [parking]: the one its vehicle has made since, up to the newest loc, when it left from here and stood
     * nowhere else after that, or else the [lastTrip]. While that trip can go on, in the `pins.catchUpHours` after it left, each new loc
     * has the log read again, but never while it is being read.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun trip(parking: Parking): Flow<LastTrip?> = isLastOfVehicle(parking).flatMapLatest { isLast ->
        val left = parking.leftMillis?.takeIf { isLast } ?: return@flatMapLatest flow { emit(lastTrip(parking)) }
        val until = Instant.ofEpochMilli(left) + Duration.ofHours(own.settings.settings.value[SettingKeys.PINS_CATCH_UP_HOURS].toLong())
        val window = TimeWindow(left - parkPinRulesOf(own.settings.settings.value).lookback.toMillis(), until.toEpochMilli())
        var before: List<LastTrip?>? = null // stays the same, so it is looked up once at most
        own.locs.observeLatest().distinctUntilChanged().conflate().transformWhile {
            emit(tripSince(parking, window) ?: (before ?: listOf(lastTrip(parking)).also { before = it }).single())
            clock.instant() < until
        }
    }.distinctUntilChanged()

    private fun isLastOfVehicle(parking: Parking): Flow<Boolean> = parkPins.observeAll().map { pins ->
        val pin = pins.firstOrNull { ParkingSource.Pin(it.id) == parking.source }
        pin != null && pin.vehicle?.let { lastPinOf(pins, it.id) }?.id == pin.id
    }.distinctUntilChanged()

    /** The trip that left from [parking], in what the log has in [window]. */
    private suspend fun tripSince(parking: Parking, window: TimeWindow): LastTrip? = withContext(dispatcher) {
        val settings = own.settings.settings.value
        val rules = parkPinRulesOf(settings)
        val track = analyse(window, settings)
        tripFrom(parking, tripsOf(track.ridden(), rules, now = clock.instant()), track.points.map { it.point }, rules.minStop)
    }

    /**
     * The trip that ended at [parking], read from the log as the pins are; null when it holds none, as for a parking set by hand. It is
     * looked for in the `pins.catchUpHours` before the parking.
     */
    suspend fun lastTrip(parking: Parking): LastTrip? = withContext(dispatcher) {
        if (parking.transport == null) return@withContext null
        val settings = own.settings.settings.value
        val rules = parkPinRulesOf(settings)
        val from = parking.timeMillis - Duration.ofHours(settings[SettingKeys.PINS_CATCH_UP_HOURS].toLong()).toMillis()
        // On to where the trip is known to have ended, and a stop further, as its end can have moved.
        val to = parking.timeMillis + rules.minStop.multipliedBy(2).toMillis()
        val track = analyse(TimeWindow(from, to), settings)
        val trips = tripsOf(track.ridden(), rules, Instant.ofEpochMilli(to), closed = true)
        lastTripTo(parking, trips, track.points.map { it.point }, rules.minStop)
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
