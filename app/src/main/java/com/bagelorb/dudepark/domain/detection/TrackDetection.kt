package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.Loc

/**
 * The detection pipeline as the app runs it with merging on: the locs of a time window become track points. The merging sees the
 * inaccurate locs as evidence but doesn't show them ([DetectionSettings.accuracyLimitMeters]). With merging off the analysis calls
 * [undetectedTrack] instead. Neither sees a jump ([withoutJumps]). [estimates] are the window's activity estimates.
 */
fun detectTrack(
    locs: List<Loc>,
    estimates: List<ActivityEstimate>,
    settings: DetectionSettings,
    /** Throws to abandon a recompute that a newer one has overtaken; called between locs. */
    checkCancelled: () -> Unit = {},
): List<TrackPoint> = mergeStationaryPeriods(plausible(locs, settings), settings, settings.accuracyLimitMeters, estimates, checkCancelled)

/** Every counted loc as its own point, but for the jumps: the track with merging off. */
fun undetectedTrack(locs: List<Loc>, settings: DetectionSettings, checkCancelled: () -> Unit = {}): List<TrackPoint> =
    filterInaccurate(plausible(locs, settings), settings.accuracyLimitMeters).map {
        checkCancelled()
        TrackPoint.Single(it)
    }

private fun plausible(locs: List<Loc>, settings: DetectionSettings) = withoutJumps(locs.sortedBy { it.time }, settings)
