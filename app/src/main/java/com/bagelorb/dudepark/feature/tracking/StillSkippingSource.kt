package com.bagelorb.dudepark.feature.tracking

import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.location.LocationSource
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsRepository
import com.bagelorb.dudepark.domain.detection.distanceMeters
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withContext

/**
 * A [LocationSource] whose [locs] leave the GPS of [source] alone while the [estimates] are sure that the user is still: from
 * `tracking.stillMinutes` of nothing but sure *Still* until the first estimate that isn't. Meanwhile the most accurate loc of that
 * standstill is repeated at the loc interval, with [Loc.REPEATED] as its provider, so what reads the log sees someone who stays, not a
 * recording gap. Without estimates the GPS just goes on. A cancelled collector is told what was still to be repeated.
 */
class StillSkippingSource(
    private val source: LocationSource,
    private val estimates: ActivityEstimateRepository,
    private val settings: SettingsRepository,
    private val clock: Clock,
) : LocationSource by source {
    private val _mayBeSilent = MutableStateFlow(false)

    /**
     * Whether it is no wonder that no locs come in: the GPS rests, or the user is still where it has no reception. Before the first loc
     * of a recording only the rest counts, as Android may be giving it none at all.
     */
    val mayBeSilent: StateFlow<Boolean> = _mayBeSilent.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun locs(intervalMillis: Long, onCancelled: suspend (List<Loc>) -> Unit): Flow<Loc> = flow {
        val current = settings.settings.value
        val standstill = Standstill(
            surePercent = current[SettingKeys.STILL_CONFIDENCE_PERCENT],
            settleTime = Duration.ofMinutes(current[SettingKeys.STILL_MINUTES].toLong()),
            locInterval = Duration.ofMillis(intervalMillis),
            estimateInterval = Duration.ofSeconds(current[SettingKeys.ACTIVITY_INTERVAL_SECONDS].toLong()),
            nearMeters = current[SettingKeys.PINS_NEAR_METERS],
        )
        val isPolling = MutableStateFlow(true)
        val polled = isPolling.flatMapLatest { if (it) source.locs(intervalMillis).map(Event::Polled) else ticks(intervalMillis) }
        // The first one is the newest of before this recording: it says nothing about now.
        val estimated = estimates.observeLatest().drop(1).filterNotNull().distinctUntilChanged()
        var due = emptyList<Loc>()
        try {
            merge(polled, estimated.map(Event::Estimated)).collect { event ->
                due = when (event) {
                    is Event.Polled -> listOf(event.loc).also { standstill.onLoc(event.loc) }
                    Event.Tick -> standstill.onSilence(clock.instant())
                    is Event.Estimated -> standstill.onEstimate(event.estimate)
                }
                isPolling.value = !standstill.isSettled
                _mayBeSilent.value = standstill.mayBeSilent
                due.forEach { emit(it) }
                due = emptyList()
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) { onCancelled(due + standstill.onSilence(clock.instant())) }
            throw e
        } finally {
            _mayBeSilent.value = false
        }
    }

    /** Keeps the log up to date while Google gives no estimates; it stops while the phone sleeps, and catches up after that. */
    private fun ticks(intervalMillis: Long): Flow<Event> = flow {
        while (true) {
            delay(intervalMillis)
            emit(Event.Tick)
        }
    }

    private sealed interface Event {
        data object Tick : Event

        class Polled(val loc: Loc) : Event

        class Estimated(val estimate: ActivityEstimate) : Event
    }
}

/** Whether the user stands still, for how long and where. */
private class Standstill(
    private val surePercent: Int,
    private val settleTime: Duration,
    private val locInterval: Duration,
    private val estimateInterval: Duration,
    /** Locs further apart than this, beyond their errors, are of someone who moves, whatever the estimates say. */
    private val nearMeters: Int,
) {
    /** The first of the sure estimates in a row; null when the last one wasn't sure. */
    private var since: Instant? = null

    /** The most accurate loc since [since]. */
    private var place: Loc? = null

    /** The time of the newest loc, repeated ones included. */
    private var lastLoc: Instant = Instant.MIN

    /** Whether the user has been still long enough, at a known place, to do without the GPS. */
    var isSettled = false
        private set

    val mayBeSilent get() = isSettled || (since != null && lastLoc != Instant.MIN)

    fun onLoc(loc: Loc) {
        lastLoc = loc.time
        val best = place
        if (best != null && areApart(best, loc)) {
            since = null
            place = null
            isSettled = false // one can still come in when the GPS has just been left alone
            return
        }
        if (since != null && (best == null || errorOf(loc) <= errorOf(best))) place = loc
    }

    /**
     * Takes in [estimate] and returns the locs to repeat up to it. Google may give no estimates during a long standstill and begins
     * again when the phone moves, so silence counts as still, except for the last interval before an estimate that isn't sure.
     */
    fun onEstimate(estimate: ActivityEstimate): List<Loc> {
        val isStill = (estimate.confidences[ActivityType.STILL] ?: 0) >= surePercent
        val repeated = if (isSettled) repeatUntil(if (isStill) estimate.time else estimate.time - estimateInterval) else emptyList()
        if (isStill) {
            val start = since ?: estimate.time.also { since = it }
            if (place != null && Duration.between(start, estimate.time) >= settleTime) isSettled = true
        } else {
            since = null
            place = null
            isSettled = false
        }
        return repeated
    }

    /** The locs to repeat when it is [now] and no estimate came: not the last interval, in which the user can have left. */
    fun onSilence(now: Instant): List<Loc> = if (isSettled) repeatUntil(now - estimateInterval) else emptyList()

    private fun areApart(a: Loc, b: Loc): Boolean =
        distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude) > nearMeters + (a.accuracyMeters ?: 0f) + (b.accuracyMeters ?: 0f)

    private fun repeatUntil(end: Instant): List<Loc> {
        val still = place?.copy(speedMetersPerSecond = null, bearingDegrees = null, provider = Loc.REPEATED, extra = null)
            ?: return emptyList()
        return generateSequence(lastLoc + locInterval) { it + locInterval }.takeWhile { it <= end }
            .map { still.copy(time = it) }.toList().also { locs -> locs.lastOrNull()?.let { lastLoc = it.time } }
    }

    private fun errorOf(loc: Loc): Float = loc.accuracyMeters ?: Float.MAX_VALUE
}
