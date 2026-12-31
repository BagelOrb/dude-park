package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.Loc

/**
 * Merges periods of standing still into one [TrackPoint.Stationary] each; the other locs stay [TrackPoint.Single], those of a Move with its
 * [TrackMove]. The shown locs are segmented into Stops and Moves ([segmentTrack], docs/specs/track-segmentation.md) and then the Stops at
 * one spot are bridged across gaps of up to [DetectionSettings.maxBridgeGap] (see [bridgePeriods], docs/specs/still-period-gaps.md).
 *
 * With an [accuracyLimit] (null: nothing is hidden), locs without accuracy or with a worse one are not segmented and not shown,
 * but they count as evidence of movement between periods, like the [estimates] (the window's activity estimates).
 * [fittedBlocks] holds what the segmentation keeps from one run to the next.
 * [checkCancelled] is called throughout, from several threads, and may throw to abandon the work.
 */
fun mergeStationaryPeriods(
    locs: List<Loc>,
    settings: DetectionSettings,
    accuracyLimit: Float? = null,
    estimates: List<ActivityEstimate> = emptyList(),
    fittedBlocks: FittedBlocks = FittedBlocks(),
    checkCancelled: () -> Unit = {},
): List<TrackPoint> {
    val (hidden, shown) = locs.sortedBy { it.time }.partition {
        accuracyLimit != null && !(it.accuracyMeters?.let { a -> a > 0f && a <= accuracyLimit } ?: false)
    }
    val items = segmentTrack(shown, settings, fittedBlocks, checkCancelled)
        .flatMap { it.toBridgeItems(settings) }
        .sortedBy { it.startTime } // stable: a Lone loc follows the Stop it lies in
    return bridgePeriods(items, hidden, estimates, settings, checkCancelled).map {
        when (it) {
            is BridgeItem.Period -> it.period.toTrackPoint()
            is BridgeItem.Lone -> TrackPoint.Single(it.loc, it.move)
        }
    }
}

/** Only a Stop is a period (and so can be a side of a bridge); the locs of a Move are lone items, which are evidence or outliers. */
private fun TrackSegment.toBridgeItems(settings: DetectionSettings): List<BridgeItem> = when (this) {
    is TrackSegment.Stop -> listOf(BridgeItem.Period(StillPeriod.of(locs, settings.errorCorrelation)))
    is TrackSegment.Move -> {
        val move = TrackMove(locs.first().time, locs.last().time, eastMetersPerMinute, northMetersPerMinute)
        locs.map { BridgeItem.Lone(it, move) }
    }
    is TrackSegment.Lone -> listOf(BridgeItem.Lone(loc))
}
