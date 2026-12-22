package com.bagelorb.dudepark.core.pins

import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.data.ParkPinRepository
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.settings.parkPinRulesOf
import com.bagelorb.dudepark.core.track.AnalysedTrack
import com.bagelorb.dudepark.core.track.TrackLog
import com.bagelorb.dudepark.core.track.analyseTrack
import com.bagelorb.dudepark.core.track.tuningOf
import com.bagelorb.dudepark.domain.detection.activityClass
import com.bagelorb.dudepark.domain.pins.ParkPinRules
import com.bagelorb.dudepark.domain.pins.ongoingSince
import com.bagelorb.dudepark.domain.pins.pinChanges
import com.bagelorb.dudepark.domain.pins.tripsOf
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Keeps the park pins up with my own log: a trip that ended leaves a pin, one that starts near a pin takes it away. Each look
 * runs the detection over the log since the trip that is still going, or at the first look over the last `pins.catchUpHours`. Looking
 * twice changes nothing, so a restart needs no memory. A failure goes to [log] and is never thrown, so it can't stop tracking.
 */
class ParkPinKeeper(
    private val locs: LocRepository,
    private val estimates: ActivityEstimateRepository,
    private val pins: ParkPinRepository,
    private val settings: SettingsAccess,
    private val clock: Clock,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val log: (message: String, error: Throwable) -> Unit,
) {
    private val running = Mutex()

    /** The trips that ended before this have their pins; null before the first look. */
    private var settledUntil: Instant? = null

    suspend fun onLocSaved() = look(closed = false)

    /** What the trip did so far is all there is: it ends here. Runs to the end even while the recording is being cancelled. */
    suspend fun onTrackingStopped() = withContext(NonCancellable) { look(closed = true) }

    /** At app start: what ended while the app was gone. */
    suspend fun catchUp() = look(closed = false)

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
        val settled = settledUntil
        val furthest = now - Duration.ofHours(current[SettingKeys.PINS_CATCH_UP_HOURS].toLong())
        val from = if (settled == null) furthest else maxOf(settled - lookback(rules), furthest)
        val (track, isCut) = trackSince(from, current, rules) ?: run {
            settledUntil = now
            return
        }
        val points = track.points.map { it.point }
        // What had ended before the last look is done; the log read now may hold only a part of it.
        val trips = tripsOf(points, track.pieces, rules, now, closed, isCut)
            .filter { settled == null || it.endMillis > settled.toEpochMilli() }
        val changes = pinChanges(pins.parkedOrSince((from - rules.minStop).toEpochMilli()), trips, rules)
        if (!changes.isEmpty) pins.apply(changes)
        settledUntil = ongoingSince(points, track.pieces, rules, now) ?: now
    }

    /** How much of the log before a trip its start needs: the stop it left, and the ride before a gap it may be going on from. */
    private fun lookback(rules: ParkPinRules): Duration = rules.maxBridgeGap + rules.minStop.multipliedBy(2)

    /** The track since [from] and whether the log goes on before it; null when no estimate says that anything was ridden. */
    private suspend fun trackSince(from: Instant, current: Settings, rules: ParkPinRules): Pair<AnalysedTrack, Boolean>? {
        val tuning = tuningOf(current).copy(mergeStationary = true)
        val window = TimeWindow(from.toEpochMilli(), null)
        val since = estimates.observeBetween(window, tuning.detection.estimateMaxAge).first().sortedBy { it.time }
        if (since.none { estimate -> Transport.entries.any { it.activityClass == estimate.activityClass() } }) return null
        val before = TimeWindow((from - rules.maxGap).toEpochMilli(), from.toEpochMilli())
        val log = TrackLog(null, TimeFilter.All, window, locs.observeBetween(window).first().sortedBy { it.time }, since)
        return analyseTrack(log, tuning) to (locs.count(before) > 0)
    }
}
