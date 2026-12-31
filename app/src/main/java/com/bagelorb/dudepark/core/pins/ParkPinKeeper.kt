package com.bagelorb.dudepark.core.pins

import com.bagelorb.dudepark.core.data.OwnData
import com.bagelorb.dudepark.core.data.ParkPinRepository
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.parkPinRulesOf
import com.bagelorb.dudepark.core.track.AnalysedTrack
import com.bagelorb.dudepark.core.track.analyseTrack
import com.bagelorb.dudepark.core.track.readTrackLog
import com.bagelorb.dudepark.core.track.tuningOf
import com.bagelorb.dudepark.domain.detection.distanceMeters
import com.bagelorb.dudepark.domain.pins.OpenPeriod
import com.bagelorb.dudepark.domain.pins.ParkPinRules
import com.bagelorb.dudepark.domain.pins.pinChanges
import com.bagelorb.dudepark.domain.pins.tripsOf
import com.bagelorb.dudepark.domain.pins.unsettledSince
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Keeps the park pins up with my [own] log: a trip that ended leaves a pin, one that starts takes the closest away. Each look
 * runs the detection over the recent log, or at the first look over the last `pins.catchUpHours`. What trips did in the last
 * [ParkPinRules.lookback], or since the start of one that went on in it, is decided anew each time, as the class of a ride can still
 * turn. So a restart needs no memory. After each look every pin is of a vehicle, also those that a restore or an older version left
 * without. A failure goes to [log] and is never thrown, so it can't stop tracking.
 */
class ParkPinKeeper(
    private val own: OwnData,
    private val pins: ParkPinRepository,
    private val clock: Clock,
    /** Where the looks run that nobody waits for. */
    scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    /**
     * Gets the ids of the pins that a look has just added, once they have their vehicle; not after [startOver], as those are of the past.
     */
    private val onNewPins: suspend (ids: Set<Long>) -> Unit,
    private val restored: RestoredPins,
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

    /** Whether what trips did in the past is still to be decided anew, so that the pins this adds are no news. */
    private var isRedoing = false

    /** The pins that were added and not passed on yet, as when a look was cut short. */
    private val newPins = mutableSetOf<Long>()

    /** What the user changed since the last look that took it in; null for nothing. */
    private val classChange = AtomicReference<ClassChange?>(null)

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

    /**
     * The user corrected the class of what the log holds from [sinceMillis] on: what trips did from there on is decided anew, as far as
     * it lies in the last `pins.catchUpHours`. What the user said about the pins themselves stays.
     */
    fun onClassesChanged(sinceMillis: Long) {
        classChange.updateAndGet { ClassChange(minOf(sinceMillis, it?.sinceMillis ?: sinceMillis)) }
        startOver()
    }

    /** What the trip did so far is all there is: it ends here. Runs to the end even while the recording is being cancelled. */
    suspend fun onTrackingStopped() = withContext(NonCancellable) {
        requested?.cancelAndJoin() // this look sees all that one would
        look(closed = true)
    }

    private suspend fun look(closed: Boolean) = running.withLock {
        val current = own.settings.settings.value
        attempt("Remembering the restored pins failed") {
            restored.follow(clock.instant() - catchUpOf(current)) {
                var isForUser = false
                if (current[SettingKeys.PINS_AUTOMATIC]) attempt("Updating the park pins failed") { isForUser = update(current, closed) }
                attempt("Linking the vehicles failed") { pins.linkVehicles(parkPinRulesOf(current).reachMeters) }
                isForUser
            }
        }
        if (newPins.isNotEmpty()) {
            attempt("Announcing the new pins failed") { onNewPins(newPins.toSet()) }
            newPins.clear()
        }
    }

    private suspend fun attempt(failure: String, block: suspend () -> Unit) {
        runCatching { withContext(dispatcher) { block() } }.onFailure {
            if (it !is Exception || it is CancellationException) throw it
            log(failure, it)
        }
    }

    /** How far back a first look goes. */
    private fun catchUpOf(current: Settings): Duration =
        maxOf(Duration.ofHours(current[SettingKeys.PINS_CATCH_UP_HOURS].toLong()), parkPinRulesOf(current).lookback.multipliedBy(2))

    /** Returns whether the user changed classes since the last look. */
    private suspend fun update(current: Settings, closed: Boolean): Boolean {
        val rules = parkPinRulesOf(current)
        val now = clock.instant()
        val lookback = rules.lookback
        if (isStartingOver.getAndSet(false)) {
            settledUntil = null
            isRedoing = true
        }
        val settled = settledUntil
        val changed = classChange.get()
        val from = maxOf(settled?.minus(lookback) ?: Instant.MIN, now - catchUpOf(current))
        val recent = now - lookback
        val (track, isCut) = trackSince(from, current, rules) ?: run {
            settledUntil = recent
            isRedoing = false
            return changed != null
        }
        val ridden = track.ridden()
        val unsettled = unsettledSince(ridden, rules, recent)
        // The first part of the log read may miss the beginning of what it shows.
        val reopened = reopenedSince(changed, rules)
        val undecided = minOf(if (settled == null) unsettled else minOf(settled, unsettled), reopened ?: Instant.MAX)
        val known = restored.knownUntil?.let { minOf(it, now) } ?: Instant.MIN // a clock that was set back mustn't freeze them
        val decisionsSince = maxOf(undecided, from + lookback, known)
        val tripsAfter = maxOf(settled ?: if (isCut) from + lookback else from, known)
        val open = OpenPeriod(tripsAfter.toEpochMilli(), decisionsSince.toEpochMilli(), reopened?.toEpochMilli())
        val trips = tripsOf(ridden, rules, now, closed, isCut)
        val changes = pinChanges(pins.parkedOrSince(from.toEpochMilli()), trips, rules, open)
        // A look that is cut short once the pins are stored leaves them for the next to pass on.
        withContext(NonCancellable) {
            val added = if (changes.isEmpty) emptyList() else pins.apply(changes)
            if (!isRedoing) newPins += added
            isRedoing = false
        }
        settledUntil = maxOf(settled ?: unsettled, unsettled) // final stays final
        classChange.compareAndSet(changed, null) // one made during this look is left for the next
        return changed != null
    }

    /** From when on the pins are open again after a change of classes; a trip begins and ends only about where its class changes. */
    private fun reopenedSince(changed: ClassChange?, rules: ParkPinRules): Instant? =
        changed?.let { Instant.ofEpochMilli(it.sinceMillis) - rules.minStop.multipliedBy(2) }

    /**
     * The track since [from] and whether the log goes on before it; null when it can hold no trip: every loc is within half of
     * `pins.minTripMeters` of the first, so no two places in it are a trip apart, and the analysis is spared.
     */
    private suspend fun trackSince(from: Instant, current: Settings, rules: ParkPinRules): Pair<AnalysedTrack, Boolean>? {
        val tuning = tuningOf(current).copy(mergeStationary = true)
        val window = TimeWindow(from.toEpochMilli(), null)
        val log = readTrackLog(own, window, tuning)
        val recorded = log.locs
        val first = recorded.firstOrNull() ?: return null
        val reach = rules.minTripMeters / 2
        if (recorded.all { distanceMeters(first.latitude, first.longitude, it.latitude, it.longitude) < reach }) return null
        val before = TimeWindow((from - rules.maxGap).toEpochMilli(), from.toEpochMilli())
        val context = currentCoroutineContext()
        return analyseTrack(log, tuning, checkCancelled = { context.ensureActive() }) to (own.locs.count(before) > 0)
    }

    /** Changed classes from [sinceMillis] on. Not a data class: a merge and its undo begin at the same time but are two changes. */
    private class ClassChange(val sinceMillis: Long)
}
