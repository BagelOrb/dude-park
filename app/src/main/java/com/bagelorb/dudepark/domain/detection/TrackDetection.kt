package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.Loc

/**
 * The detection pipeline as the screens use it with merging on: the locs of a time window become track points. The merging sees the
 * inaccurate locs as evidence but doesn't show them ([DetectionSettings.accuracyLimitMeters]). With merging off the screens call
 * [undetectedTrack] instead. [estimates] are the window's activity estimates.
 */
fun detectTrack(
    locs: List<Loc>,
    estimates: List<ActivityEstimate>,
    settings: DetectionSettings,
    /** Throws to abandon a recompute that a newer one has overtaken; called between locs. */
    checkCancelled: () -> Unit = {},
): List<TrackPoint> = mergeStationaryPeriods(locs, settings, settings.accuracyLimitMeters, estimates, checkCancelled)

/** Every counted loc as its own point: the track with merging off. */
fun undetectedTrack(locs: List<Loc>, settings: DetectionSettings, checkCancelled: () -> Unit = {}): List<TrackPoint> =
    filterInaccurate(locs, settings.accuracyLimitMeters).map {
        checkCancelled()
        TrackPoint.Single(it)
    }
