package com.bagelorb.dudepark.feature.tracking

import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.location.LocationSource
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsRepository
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

/**
 * A [LocationSource] whose [locs] leave the GPS of [source] alone while the [estimates] are sure that the user is still: from
 * `tracking.stillMinutes` of nothing but sure *Still* until the first estimate that isn't. Meanwhile the most accurate loc of that
 * standstill is repeated at the loc interval, with [REPEATED] as its provider, so what reads the log sees someone who stays, not a
 * recording gap. Without estimates the GPS just goes on.
 */
class StillSkippingSource(
    private val source: LocationSource,
    private val estimates: ActivityEstimateRepository,
    private val settings: SettingsRepository,
) : LocationSource by source {
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun locs(intervalMillis: Long): Flow<Loc> = flow {
        val current = settings.settings.value
        val standstill = Standstill(
            surePercent = current[SettingKeys.STILL_CONFIDENCE_PERCENT],
            settleTime = Duration.ofMinutes(current[SettingKeys.STILL_MINUTES].toLong()),
            locInterval = Duration.ofMillis(intervalMillis),
            estimateInterval = Duration.ofSeconds(current[SettingKeys.ACTIVITY_INTERVAL_SECONDS].toLong()),
        )
        val isPolling = MutableStateFlow(true)
        val polled = isPolling.flatMapLatest { if (it) source.locs(intervalMillis) else emptyFlow() }
        // The first one is the newest of before this recording: it says nothing about now.
        val estimated = estimates.observeLatest().drop(1).filterNotNull().distinctUntilChanged()
        merge(polled.map(Event::Polled), estimated.map(Event::Estimated)).collect { event ->
            when (event) {
                is Event.Polled -> {
                    standstill.onLoc(event.loc)
                    emit(event.loc)
                }
                is Event.Estimated -> {
                    val repeated = standstill.onEstimate(event.estimate)
                    isPolling.value = !standstill.isSettled
                    repeated.forEach { emit(it) }
                }
            }
        }
    }

    private sealed interface Event {
        class Polled(val loc: Loc) : Event

        class Estimated(val estimate: ActivityEstimate) : Event
    }

    companion object {
        /** The provider of a loc that no GPS was asked for. */
        const val REPEATED = "still"
    }
}

/** Whether the user stands still, for how long and where. */
private class Standstill(
    private val surePercent: Int,
    private val settleTime: Duration,
    private val locInterval: Duration,
    private val estimateInterval: Duration,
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

    fun onLoc(loc: Loc) {
        lastLoc = loc.time
        val best = place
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

    private fun repeatUntil(end: Instant): List<Loc> {
        val still = place?.copy(speedMetersPerSecond = null, bearingDegrees = null, provider = StillSkippingSource.REPEATED, extra = null)
            ?: return emptyList()
        return generateSequence(lastLoc + locInterval) { it + locInterval }.takeWhile { it <= end }
            .map { still.copy(time = it) }.toList().also { locs -> locs.lastOrNull()?.let { lastLoc = it.time } }
    }

    private fun errorOf(loc: Loc): Float = loc.accuracyMeters ?: Float.MAX_VALUE
}
