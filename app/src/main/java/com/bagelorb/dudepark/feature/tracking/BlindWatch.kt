package com.bagelorb.dudepark.feature.tracking

import com.bagelorb.dudepark.core.location.LocationPrerequisites
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsRepository
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Notices that a recording goes on but records nothing, and puts it in [TrackingState.blindness]: at once when location is switched off,
 * and when a loc is `tracking.noLocsMinutes` late. The time in which it [mayBeSilent] doesn't count.
 *
 * It never wakes the phone: [time] and `delay` stand still while that sleeps, and the clock of the phone plays no part. So a night in
 * Doze isn't a silence, and one is only noticed while the phone is awake.
 */
class BlindWatch(
    private val trackingState: TrackingState,
    private val prerequisites: LocationPrerequisites,
    private val mayBeSilent: StateFlow<Boolean>,
    private val settings: SettingsRepository,
    private val time: TimeSource,
) {
    /** A new recording can begin while the watch over the last one is still ending. */
    private val watching = Mutex()

    private data class Signs(val isLocationOn: Boolean, val savedLocs: Int, val mayBeSilent: Boolean)

    /** Watches one recording, until cancelled. [isResumed] is whether Android restarted it, without the user in the app. */
    suspend fun run(isResumed: Boolean) = watching.withLock {
        try {
            watch(isResumed)
        } finally {
            trackingState.setBlindness(null)
        }
    }

    private suspend fun watch(isResumed: Boolean) {
        val current = settings.settings.value
        val longestInterval = maxOf(current[SettingKeys.LOC_INTERVAL_SECONDS], current[SettingKeys.SPARSE_INTERVAL_SECONDS])
        val limit = longestInterval.seconds + current[SettingKeys.NO_LOCS_MINUTES].minutes
        var left = limit
        var savedLocs = trackingState.savedLocs.value
        combine(prerequisites.observeLocationEnabled(), trackingState.savedLocs, mayBeSilent, ::Signs)
            .distinctUntilChanged()
            .collectLatest { signs ->
                if (!signs.isLocationOn) {
                    trackingState.setBlindness(Blindness.LocationOff)
                    return@collectLatest
                }
                if (signs.savedLocs != savedLocs || trackingState.blindness.value == Blindness.LocationOff) {
                    savedLocs = signs.savedLocs
                    left = limit
                    trackingState.setBlindness(null)
                }
                if (signs.mayBeSilent || trackingState.blindness.value != null) return@collectLatest
                val start = time.markNow()
                try {
                    delay(left)
                    trackingState.setBlindness(silenceOf(isResumed))
                } finally {
                    left -= start.elapsedNow() // a standstill only pauses the count
                }
            }
    }

    private fun silenceOf(isResumed: Boolean) =
        if (isResumed && !prerequisites.backgroundLocationGranted()) Blindness.NoBackgroundAccess else Blindness.NoLocs
}
