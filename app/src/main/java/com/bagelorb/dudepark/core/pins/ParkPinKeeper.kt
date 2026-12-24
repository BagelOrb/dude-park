package com.bagelorb.dudepark.core.pins

import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.data.ParkPinRepository
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.settings.parkPinRulesOf
import com.bagelorb.dudepark.core.track.AnalysedTrack
import com.bagelorb.dudepark.core.track.TrackLog
import com.bagelorb.dudepark.core.track.analyseTrack
import com.bagelorb.dudepark.core.track.tuningOf
import com.bagelorb.dudepark.domain.detection.activityClass
import com.bagelorb.dudepark.domain.detection.distanceMeters
import com.bagelorb.dudepark.domain.pins.OpenPeriod
import com.bagelorb.dudepark.domain.pins.ParkPinRules
import com.bagelorb.dudepark.domain.pins.RiddenTrack
import com.bagelorb.dudepark.domain.pins.pinChanges
import com.bagelorb.dudepark.domain.pins.tripsOf
import com.bagelorb.dudepark.domain.pins.unsettledSince
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Keeps the park pins up with my own log: a trip that ended leaves a pin, one that starts near a pin takes it away. Each look
 * runs the detection over the recent log, or at the first look over the last `pins.catchUpHours`. What trips did in the last
 * [lookback], or since the start of one that went on in it, is decided anew each time, as the class of a ride can still turn. So a
 * restart needs no memory. A failure goes to [log] and is never thrown, so it can't stop tracking.
 */
class ParkPinKeeper(
    private val locs: LocRepository,
    private val estimates: ActivityEstimateRepository,
    private val pins: ParkPinRepository,
    private val settings: SettingsAccess,
    private val clock: Clock,
    /** Where the looks run that nobody waits for. */
    scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val log: (message: String, error: Throwable) -> Unit,
) {
    private val running = Mutex()

    /** Asks for a look; what comes in during one asks for one more. */
    private val requests = Channel<Unit>(Channel.CONFLATED)

    @Volatile
    private var requested: Job? = null

    /** What trips did before this is final; null until a first look has succeeded. */
    private var settledUntil: Instant? = null

    /** Whether the next look has to be like a first one. */
    private val isStartingOver = AtomicBoolean(false)

    init {
        scope.launch {
            requests.consumeEach { launch { look(closed = false) }.also { requested = it }.join() }
        }
    }

    /** The log has grown, or the app has just started. Returns at once: a look can take seconds, and recording mustn't wait for it. */
    fun lookSoon() {
        requests.trySend(Unit)
    }

    /** The log or the pins have changed in the past, by a restore. */
    fun startOver() {
        isStartingOver.set(true)
        lookSoon()
    }

    /** What the trip did so far is all there is: it ends here. Runs to the end even while the recording is being cancelled. */
    suspend fun onTrackingStopped() = withContext(NonCancellable) {
        requested?.cancelAndJoin() // this look sees all that one would
        look(closed = true)
    }

    private suspend fun look(closed: Boolean) = running.withLock {
        val current = settings.settings.value
        if (!current[SettingKeys.PINS_AUTOMATIC]) return@withLock
        runCatching { withContext(dispatcher) { update(current, closed) } }.onFailure {
            if (it !is Exception || it is CancellationException) throw it
            log("Updating the park pins failed", it)
        }
    }

    private suspend fun update(current: Settings, closed: Boolean) {
        val rules = parkPinRulesOf(current)
        val now = clock.instant()
        val lookback = lookback(rules)
        val catchUp = maxOf(Duration.ofHours(current[SettingKeys.PINS_CATCH_UP_HOURS].toLong()), lookback.multipliedBy(2))
        if (isStartingOver.getAndSet(false)) settledUntil = null
        val settled = settledUntil
        val from = maxOf(settled?.minus(lookback) ?: Instant.MIN, now - catchUp)
        val recent = now - lookback
        val (track, isCut) = trackSince(from, current, rules) ?: run {
            settledUntil = recent
            return
        }
        val ridden = RiddenTrack(
            points = track.points.map { it.point },
            pieces = track.pieces,
            estimates = track.points.map { it.estimate?.activityClass() },
        )
        val unsettled = unsettledSince(ridden, rules, recent)
        // The first part of the log read may miss the beginning of what it shows.
        val decisionsSince = maxOf(if (settled == null) unsettled else minOf(settled, unsettled), from + lookback)
        val tripsAfter = settled ?: if (isCut) from + lookback else from
        val open = OpenPeriod(tripsAfter.toEpochMilli(), decisionsSince.toEpochMilli())
        val trips = tripsOf(ridden, rules, now, closed, isCut)
        val changes = pinChanges(pins.parkedOrSince(from.toEpochMilli()), trips, rules, open)
        if (!changes.isEmpty) pins.apply(changes)
        settledUntil = maxOf(settled ?: unsettled, unsettled) // final stays final
    }

    /** How long something can still turn out otherwise, and how much of the log before a trip its start needs. */
    private fun lookback(rules: ParkPinRules): Duration = rules.maxBridgeGap + rules.minStop.multipliedBy(2)

    /**
     * The track since [from] and whether the log goes on before it; null when it can hold no trip: every loc is within half of
     * `pins.minTripMeters` of the first, so no two places in it are a trip apart, and the analysis is spared.
     */
    private suspend fun trackSince(from: Instant, current: Settings, rules: ParkPinRules): Pair<AnalysedTrack, Boolean>? {
        val tuning = tuningOf(current).copy(mergeStationary = true)
        val window = TimeWindow(from.toEpochMilli(), null)
        val since = estimates.observeBetween(window, tuning.detection.estimateMaxAge).first().sortedBy { it.time }
        val recorded = locs.observeBetween(window).first().sortedBy { it.time }
        val first = recorded.firstOrNull() ?: return null
        val reach = rules.minTripMeters / 2
        if (recorded.all { distanceMeters(first.latitude, first.longitude, it.latitude, it.longitude) < reach }) return null
        val before = TimeWindow((from - rules.maxGap).toEpochMilli(), from.toEpochMilli())
        val log = TrackLog(null, TimeFilter.All, window, recorded, since)
        val context = currentCoroutineContext()
        return analyseTrack(log, tuning, checkCancelled = { context.ensureActive() }) to (locs.count(before) > 0)
    }
}
