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
import com.bagelorb.dudepark.domain.pins.tripsOf
import com.bagelorb.dudepark.domain.spots.CurrentSpots
import com.bagelorb.dudepark.domain.spots.LastTrip
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
import com.bagelorb.dudepark.domain.spots.StoryStep
import com.bagelorb.dudepark.domain.spots.currentSpots
import com.bagelorb.dudepark.domain.spots.lastTripTo
import com.bagelorb.dudepark.domain.spots.otherSpots
import com.bagelorb.dudepark.domain.spots.rideEnds
import com.bagelorb.dudepark.domain.spots.spotHistory
import com.bagelorb.dudepark.domain.spots.spotStory
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * The parking spots in my [own] data, for the screens that answer "where did I park?". What is parked now follows from the stored
 * [parkPins] and parking marks alone, so it is there at once; the log is only analysed for the other places and for a spot's
 * story. An opened export and the time range of the raw data change nothing here.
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

    /** What was recorded in the `pins.storyMinutes` before and after [spot]. */
    suspend fun story(spot: ParkingSpot): List<StoryStep> = withContext(dispatcher) {
        val settings = own.settings.settings.value
        val around = Duration.ofMinutes(settings[SettingKeys.PINS_STORY_MINUTES].toLong()).toMillis()
        val from = spot.timeMillis - around
        val to = spot.timeMillis + around
        // Read more than is told: a class is decided with what lies around it.
        val track = analyse(TimeWindow(from - around, to + around), settings)
        spotStory(track.periods, spot.timeMillis, from, to)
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
