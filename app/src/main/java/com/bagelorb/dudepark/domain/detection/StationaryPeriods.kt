package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.LocationFix

/**
 * Merges periods of standing still into one [TrackPoint.Stationary] each (periods of one fix stay [TrackPoint.Single]): the fixes are sorted by
 * time, segmented into stops and moves ([segmentTrack], docs/specs/track-segmentation.md), and the stops at one spot are bridged across gaps of up
 * to [DetectionSettings.maxBridgeGap] (see [bridgePeriods], docs/specs/still-period-gaps.md).
 *
 * With an [accuracyLimit] (null: nothing is hidden), fixes without accuracy or with a worse one are not segmented and not shown, but they
 * count as evidence of movement between periods, like the [estimates] (the window's activity estimates).
 */
fun mergeStationaryPeriods(
    fixes: List<LocationFix>,
    settings: DetectionSettings,
    accuracyLimit: Float? = null,
    estimates: List<ActivityEstimate> = emptyList(),
): List<TrackPoint> {
    val (hidden, shown) = fixes.sortedBy { it.time }.partition { accuracyLimit != null && !(it.accuracyMeters?.let { a -> a > 0f && a <= accuracyLimit } ?: false) }
    val items = segmentTrack(shown, settings).flatMap { segment ->
        when (segment) {
            is TrackSegment.Stop -> listOf(BridgeItem.Period(StillPeriod.of(segment.fixes, settings.errorCorrelation)))
            // The fixes of a Move are drawn as single fixes; as lone items they still count as evidence between two stops.
            is TrackSegment.Move -> segment.fixes.map { BridgeItem.Lone(it) }
            // A single fix with an accuracy is a period of one member, which a bridged stop may take in; one without stays lone.
            is TrackSegment.Lone ->
                listOf(if (segment.fix.hasUsableAccuracy(settings)) BridgeItem.Period(StillPeriod.of(listOf(segment.fix), settings.errorCorrelation)) else BridgeItem.Lone(segment.fix))
        }
    }
    return bridgePeriods(items, hidden, estimates, settings).map {
        when (it) {
            is BridgeItem.Period -> it.period.toTrackPoint()
            is BridgeItem.Lone -> TrackPoint.Single(it.fix)
        }
    }
}
