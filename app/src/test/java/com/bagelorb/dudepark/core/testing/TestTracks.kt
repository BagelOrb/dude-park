package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.track.AnalysedTrack
import com.bagelorb.dudepark.core.track.TrackLog
import com.bagelorb.dudepark.core.track.Tuning
import com.bagelorb.dudepark.core.track.classifyTrack
import com.bagelorb.dudepark.domain.classification.testClassification
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Duration

/** A hand-made track of [points] analysed as the app would, with the estimates sorted as the analysis gets them. */
fun analysedTrackOf(
    points: List<TrackPoint>,
    estimates: List<ActivityEstimate> = emptyList(),
    estimateMaxAge: Duration = testDetection.estimateMaxAge,
    maxGap: Duration = testDetection.maxGap,
    checkCancelled: () -> Unit = {},
): AnalysedTrack {
    val log = TrackLog(null, TimeFilter.All, TimeWindow(null, null), emptyList(), estimates.sortedBy { it.time })
    val tuning = Tuning(
        testDetection.copy(estimateMaxAge = estimateMaxAge, maxGap = maxGap),
        mergeStationary = true,
        testClassification.copy(estimateMaxAge = estimateMaxAge, maxGap = maxGap),
    )
    return classifyTrack(log, tuning, points, checkCancelled)
}
