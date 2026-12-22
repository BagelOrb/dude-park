package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.LocationFix
import java.time.Duration
import java.time.Instant
import kotlin.math.exp
import kotlin.math.expm1
import kotlin.math.ln1p
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A period of standing still: [members] (fixes with an accuracy, in time order) give the position and accuracy; [outliers] are fixes
 * bridged inside the period, which count as fixes but not toward position or accuracy. The statistics are in docs/specs/still-period-gaps.md:
 * the position is the inverse-variance weighted mean, and the period's σ² is σ_iv² · n / n_eff (see [effectiveSamples]).
 */
internal class StillPeriod private constructor(
    val members: List<LocationFix>,
    val outliers: List<LocationFix>,
    private val correlation: Duration,
    private val weightSum: Double,
    private val latitudeSum: Double,
    private val longitudeSum: Double,
    /** n_eff: 1 + Σ min(Δt, τ)/τ over the intervals between successive members. At most the member count, and a long gap adds only one. */
    val effectiveSamples: Double,
) {
    val fixCount get() = members.size + outliers.size
    val startTime: Instant get() = members.first().time
    val endTime: Instant get() = members.last().time
    val latitude get() = latitudeSum / weightSum
    val longitude get() = longitudeSum / weightSum

    /** σ_period per axis in metres. One fix, or fixes at one moment, give no gain over their own σ. */
    val sigma: Double get() = sqrt(members.size / (weightSum * effectiveSamples))

    /** The 68 % radius of [sigma]: the accuracy of the stationary point. */
    val accuracyMeters: Float get() = accuracyFromSigma(sigma).toFloat()

    fun withMember(fix: LocationFix): StillPeriod = joined(of(listOf(fix), correlation), emptyList(), outliers)

    /** This period and [after] as one, with the visible [between] fixes as outliers; the intervals of n_eff run over the combined members. */
    fun bridged(after: StillPeriod, between: List<LocationFix>): StillPeriod = joined(after, between, outliers + after.outliers)

    private fun joined(after: StillPeriod, between: List<LocationFix>, allOutliers: List<LocationFix>): StillPeriod {
        val gap = Duration.between(endTime, after.startTime).coerceAtLeast(Duration.ZERO)
        return StillPeriod(
            members + after.members,
            allOutliers + between,
            correlation,
            weightSum + after.weightSum,
            latitudeSum + after.latitudeSum,
            longitudeSum + after.longitudeSum,
            effectiveSamples + after.effectiveSamples - 1 + intervalSamples(gap, correlation),
        )
    }

    fun toTrackPoint(): TrackPoint =
        if (members.size == 1 && outliers.isEmpty()) {
            TrackPoint.Single(members.single())
        } else {
            TrackPoint.Stationary(latitude, longitude, startTime, endTime, fixCount, accuracyMeters, outliers.size)
        }

    companion object {
        /** A period of the [fixes] (all with an accuracy above 0), in any order. */
        fun of(fixes: List<LocationFix>, correlation: Duration): StillPeriod {
            val sorted = fixes.sortedBy { it.time }
            var weightSum = 0.0
            var latitudeSum = 0.0
            var longitudeSum = 0.0
            var samples = 1.0
            sorted.forEachIndexed { index, fix ->
                val sigma = sigmaFromAccuracy(requireNotNull(fix.accuracyMeters).toDouble())
                val weight = 1 / (sigma * sigma)
                weightSum += weight
                latitudeSum += fix.latitude * weight
                longitudeSum += fix.longitude * weight
                if (index > 0) samples += intervalSamples(Duration.between(sorted[index - 1].time, fix.time), correlation)
            }
            return StillPeriod(sorted, emptyList(), correlation, weightSum, latitudeSum, longitudeSum, samples)
        }

        private fun intervalSamples(interval: Duration, correlation: Duration): Double =
            min(interval.toMillis().toDouble(), correlation.toMillis().toDouble()) / correlation.toMillis()
    }
}

/** What bridging works on, in time order: a [Period] of still fixes, or a [Lone] fix that belongs to no period. */
internal sealed interface BridgeItem {
    val startTime: Instant

    /** Every fix of the item, for the evidence between two periods. */
    val fixes: List<LocationFix>

    class Period(val period: StillPeriod) : BridgeItem {
        override val startTime: Instant get() = period.startTime
        override val fixes: List<LocationFix> get() = period.members + period.outliers
    }

    class Lone(val fix: LocationFix) : BridgeItem {
        override val startTime: Instant get() = fix.time
        override val fixes: List<LocationFix> get() = listOf(fix)
    }
}

private val MOVING_TYPES = setOf(ActivityType.IN_VEHICLE, ActivityType.ON_BICYCLE, ActivityType.ON_FOOT, ActivityType.WALKING, ActivityType.RUNNING)

/**
 * Bridges gaps between periods at one spot (docs/specs/still-period-gaps.md): one greedy walk over [items] (in time order). For each period A of
 * two or more members, the first later period B that starts at most [DetectionSettings.maxBridgeGap] after A ends, is at A's spot, has no sign of
 * movement in the visible fixes between (the items between, plus the [hidden] fixes), and none in the [estimates], is merged with A and everything
 * between them; the walk continues from the merged period. Pure and independent of how the periods were found, so segmentation can reuse it.
 */
internal fun bridgePeriods(
    items: List<BridgeItem>,
    hidden: List<LocationFix>,
    estimates: List<ActivityEstimate>,
    settings: DetectionSettings,
    checkCancelled: () -> Unit = {},
): List<BridgeItem> {
    val result = items.toMutableList()
    val evidenceHidden = hidden.filter { (it.accuracyMeters ?: 0f) > 0f }.sortedBy { it.time }
    var i = 0
    while (i < result.size) {
        checkCancelled()
        val a = (result[i] as? BridgeItem.Period)?.period
        val merged = if (a != null && a.members.size >= 2) bridgeFrom(result, i, a, evidenceHidden, estimates, settings) else false
        if (!merged) i++
    }
    return result
}

/** Tries each later period as B for the period [a] at [index]; on the first success replaces A..B in [items] by the merged period. */
private fun bridgeFrom(
    items: MutableList<BridgeItem>,
    index: Int,
    a: StillPeriod,
    hidden: List<LocationFix>,
    estimates: List<ActivityEstimate>,
    settings: DetectionSettings,
): Boolean {
    for (j in index + 1 until items.size) {
        val candidate = items[j]
        if (Duration.between(a.endTime, candidate.startTime) > settings.maxBridgeGap) return false
        val b = (candidate as? BridgeItem.Period)?.period ?: continue
        val visibleBetween = items.subList(index + 1, j).flatMap { it.fixes }
        val hiddenBetween = hidden.filter { it.time > a.endTime && it.time < b.startTime }
        if (canBridge(a, b, visibleBetween, hiddenBetween, estimates, settings)) {
            val merged = a.bridged(b, visibleBetween)
            items.subList(index + 1, j + 1).clear()
            items[index] = BridgeItem.Period(merged)
            return true
        }
    }
    return false
}

private fun canBridge(
    a: StillPeriod,
    b: StillPeriod,
    visibleBetween: List<LocationFix>,
    hiddenBetween: List<LocationFix>,
    estimates: List<ActivityEstimate>,
    settings: DetectionSettings,
): Boolean {
    val critical = chiSquare2Critical(settings.significance)
    val spot = distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)
    if (spot * spot > critical * (a.sigma * a.sigma + b.sigma * b.sigma)) return false
    if (estimates.any { it.time > a.endTime && it.time < b.startTime && it.isMoving(settings.movingConfidence) }) return false

    val tested = (visibleBetween + hiddenBetween).filter { (it.accuracyMeters ?: 0f) > 0f }
    if (tested.isEmpty()) return true
    val combined = a.bridged(b, emptyList())
    val zSquaredMax = tested.maxOf { fix ->
        val sigma = sigmaFromAccuracy(requireNotNull(fix.accuracyMeters).toDouble())
        val distance = distanceMeters(combined.latitude, combined.longitude, fix.latitude, fix.longitude)
        distance * distance / (sigma * sigma + combined.sigma * combined.sigma)
    }
    // Sidak: the chance that at least one of N fixes strays this far by noise alone. N uses fixCount, so earlier outliers count too:
    // deliberately a little lenient, as the spec words it (a long stop makes one stray fix likely).
    val n = a.fixCount + b.fixCount + tested.size
    val anyStray = -expm1(n * ln1p(-exp(-zSquaredMax / 2)))
    return anyStray >= settings.significance
}

private fun ActivityEstimate.isMoving(minimumConfidence: Int): Boolean =
    mostLikely()?.let { (type, confidence) -> type in MOVING_TYPES && confidence >= minimumConfidence } == true
