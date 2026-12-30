package com.bagelorb.dudepark.feature.tracking

import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.location.LocPoller
import com.bagelorb.dudepark.core.location.LocationSource
import com.bagelorb.dudepark.core.location.Poll
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.SettingsRepository
import java.time.Duration
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

/**
 * A [LocationSource] whose [locs] come less often where a [PollPlan] expects nothing to change: every `tracking.sparseIntervalSeconds`
 * instead of the interval asked for. While the app [isVisible] they keep coming at that interval, as the user may be looking at them.
 * Everything else is left to [source].
 */
class AdaptiveSource(
    private val source: LocationSource,
    private val poller: LocPoller,
    private val estimates: ActivityEstimateRepository,
    private val settings: SettingsRepository,
    private val isVisible: StateFlow<Boolean>,
) : LocationSource by source {
    /** Outlives a plan, as recording begins anew after the user was still, often at the same place. */
    @Volatile
    private var noNetworkAt: Loc? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun locs(intervalMillis: Long, onCancelled: suspend (List<Loc>) -> Unit): Flow<Loc> = flow {
        val rules = pollRulesOf(settings.settings.value, Duration.ofMillis(intervalMillis))
        if (rules.sparseInterval <= rules.interval) {
            emitAll(poller.locs(Poll(intervalMillis)))
            return@flow
        }
        val plan = PollPlan(rules, noNetworkAt)
        val planned = MutableStateFlow(plan.poll)
        val asked = combine(planned, isVisible) { poll, visible -> if (visible) Poll(intervalMillis) else poll }.distinctUntilChanged()
        // The first one is the newest of before this: it says nothing about now.
        val estimated = estimates.observeLatest().drop(1).filterNotNull().distinctUntilChanged()
        var last: Loc? = null
        val polled = asked.flatMapLatest { poll -> poller.locs(poll).map { Event.Polled(it, poll.needsGps) } }
        merge(polled, estimated.map(Event::Estimated)).collect { event ->
            when (event) {
                is Event.Estimated -> plan.onEstimate(event.estimate)

                is Event.Polled -> if (!event.loc.isOlderThan(last, rules.sparseInterval)) {
                    val isOfUse = plan.onLoc(event.loc, event.usedGps)
                    if (isOfUse) {
                        last = event.loc
                        emit(event.loc)
                    }
                }
            }
            noNetworkAt = plan.noNetworkAt
            planned.value = plan.poll
        }
    }

    /** Whether this is [last] again or one from before it. If it is by more than the [longest] time between two, the clock was set back. */
    private fun Loc.isOlderThan(last: Loc?, longest: Duration) = last != null && time <= last.time && time >= last.time - longest

    private sealed interface Event {
        class Polled(val loc: Loc, val usedGps: Boolean) : Event

        class Estimated(val estimate: ActivityEstimate) : Event
    }
}

/** The rules of [settings] for a source that is asked for a loc each [interval]. */
fun pollRulesOf(settings: Settings, interval: Duration) = PollRules(
    interval = interval,
    sparseInterval = Duration.ofSeconds(settings[SettingKeys.SPARSE_INTERVAL_SECONDS].toLong()),
    fastMetersPerMinute = settings[SettingKeys.FAST_KMH] * METERS_PER_KM / MINUTES_PER_HOUR,
    steadyTime = Duration.ofMinutes(settings[SettingKeys.STEADY_MINUTES].toLong()),
    stayTime = Duration.ofMinutes(settings[SettingKeys.STAY_MINUTES].toLong()),
    nearMeters = settings[SettingKeys.PINS_NEAR_METERS].toDouble(),
    walkMetersPerMinute = settings[SettingKeys.PINS_WALK_METERS_PER_MINUTE].toDouble(),
    surePercent = settings[SettingKeys.MOVING_CONFIDENCE_PERCENT],
)

private const val METERS_PER_KM = 1000.0
private const val MINUTES_PER_HOUR = 60
