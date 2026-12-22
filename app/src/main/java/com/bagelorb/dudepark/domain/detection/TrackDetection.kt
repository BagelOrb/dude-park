package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.LocationFix

/**
 * The detection pipeline as the screens use it: the locs of a time window become track points. This is the one entry point of the map and
 * the Timeline, so segmentation (T18) only has to replace what is inside.
 *
 * The order: merging (which sees the inaccurate locs as evidence but doesn't show them), then hiding for the display. Without merging,
 * hiding just filters the locs. [estimates] are the window's activity estimates.
 */
fun detectTrack(
    fixes: List<LocationFix>,
    estimates: List<ActivityEstimate>,
    settings: DetectionSettings,
    mergeStationary: Boolean,
    hideInaccurate: Boolean,
    /** Throws to abandon a recompute that a newer one has overtaken; called between locs. */
    checkCancelled: () -> Unit = {},
): List<TrackPoint> {
    val accuracyLimit = if (hideInaccurate) settings.accuracyLimitMeters else null
    return if (mergeStationary) {
        mergeStationaryPeriods(fixes, settings, accuracyLimit, estimates, checkCancelled)
    } else {
        val shown = if (accuracyLimit != null) filterInaccurate(fixes, accuracyLimit) else fixes
        shown.map {
            checkCancelled()
            TrackPoint.Single(it)
        }
    }
}
