package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.LocationFix
import java.time.Duration

/**
 * Merges periods of standing still into one [TrackPoint.Stationary] each (periods of one fix stay [TrackPoint.Single]).
 * Fixes are sorted by time first. A fix joins a period when it is not significantly (level [DetectionSettings.significance]) away from the
 * period's mean, measured against the period's combined σ; afterwards periods at one spot are bridged across gaps of up to
 * [DetectionSettings.maxBridgeGap] (see [bridgePeriods]). The rules and the statistics are in docs/specs/still-period-gaps.md.
 *
 * With an [accuracyLimit] (null: nothing is hidden), fixes without accuracy or with a worse one never join or start a period and are not shown,
 * but they count as evidence of movement between periods, like the [estimates] (the window's activity estimates).
 */
fun mergeStationaryPeriods(
    fixes: List<LocationFix>,
    settings: DetectionSettings,
    accuracyLimit: Float? = null,
    estimates: List<ActivityEstimate> = emptyList(),
    checkCancelled: () -> Unit = {},
): List<TrackPoint> {
    val (hidden, shown) = fixes.sortedBy { it.time }.partition { accuracyLimit != null && !(it.accuracyMeters?.let { a -> a > 0f && a <= accuracyLimit } ?: false) }
    val critical = chiSquare2Critical(settings.significance)
    val items = mutableListOf<BridgeItem>()
    var period: StillPeriod? = null

    fun close() {
        period?.let { items += BridgeItem.Period(it) }
        period = null
    }

    for (fix in shown) {
        checkCancelled()
        val accuracy = fix.accuracyMeters?.takeIf { it > 0f && it <= settings.maxJoinAccuracyMeters }
        val current = period
        when {
            accuracy == null -> {
                close()
                items += BridgeItem.Lone(fix)
            }
            current != null && accepts(current, fix, accuracy, critical, settings.maxGap) -> period = current.withMember(fix)
            else -> {
                close()
                period = StillPeriod.of(listOf(fix), settings.errorCorrelation)
            }
        }
    }
    close()
    return bridgePeriods(items, hidden, estimates, settings, checkCancelled).map {
        when (it) {
            is BridgeItem.Period -> it.period.toTrackPoint()
            is BridgeItem.Lone -> TrackPoint.Single(it.fix)
        }
    }
}

private fun accepts(period: StillPeriod, fix: LocationFix, accuracy: Float, critical: Double, maxGap: Duration): Boolean {
    val fixSigma = sigmaFromAccuracy(accuracy.toDouble())
    val distance = distanceMeters(period.latitude, period.longitude, fix.latitude, fix.longitude)
    return Duration.between(period.endTime, fix.time) <= maxGap && distance * distance <= critical * (fixSigma * fixSigma + period.sigma * period.sigma)
}
