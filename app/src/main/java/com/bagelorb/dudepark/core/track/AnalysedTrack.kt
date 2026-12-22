package com.bagelorb.dudepark.core.track

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.detectionSettingsOf
import com.bagelorb.dudepark.domain.detection.DetectedSpan
import com.bagelorb.dudepark.domain.detection.DetectionSettings
import com.bagelorb.dudepark.domain.detection.TrackPiece
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.detection.activityClass
import com.bagelorb.dudepark.domain.detection.detectTrack
import com.bagelorb.dudepark.domain.detection.matchedAt
import com.bagelorb.dudepark.domain.detection.spansOfTrack
import com.bagelorb.dudepark.domain.detection.stopClass
import com.bagelorb.dudepark.domain.detection.trackPieces
import com.bagelorb.dudepark.domain.detection.undetectedTrack

/**
 * A track point with its class and the estimate matched to its start. A stationary period is in the class of its span, a loc of a
 * Move in the Move's (both `stopClass`, where Unknown never votes), any other loc in the class of its [estimate], Unknown without one.
 */
data class AnalysedPoint(val point: TrackPoint, val activityClass: ActivityClass, val estimate: ActivityEstimate?)

/** The settings the detection depends on: a change of any other setting analyses nothing again. */
data class Tuning(val detection: DetectionSettings, val mergeStationary: Boolean)

fun tuningOf(settings: Settings) = Tuning(detectionSettingsOf(settings), settings.bool(SettingKeys.MAP_MERGE_STATIONARY))

/**
 * The part of the log that is analysed: the [locs] and [estimates] of [window], both sorted by time. [time] is the filter the window
 * was made for, and [source] tells whose log it is (null: my own).
 */
data class TrackLog(
    val source: Any?,
    val time: TimeFilter,
    val window: TimeWindow,
    val locs: List<Loc>,
    val estimates: List<ActivityEstimate>,
)

/**
 * What detection makes of a [log] with a [tuning]: the track [points] in time order, the [pieces] between each two of them and what
 * it says over time ([spans]). Compared by identity, so a new instance is a new detection run.
 */
class AnalysedTrack(
    val log: TrackLog,
    val tuning: Tuning,
    val points: List<AnalysedPoint>,
    val pieces: List<TrackPiece>,
    val spans: List<DetectedSpan>,
)

/** Runs the detection over [log]; [checkCancelled] throws to abandon a run that a newer one has overtaken. */
fun analyseTrack(log: TrackLog, tuning: Tuning, checkCancelled: () -> Unit = {}): AnalysedTrack {
    val track = if (tuning.mergeStationary) {
        detectTrack(log.locs, log.estimates, tuning.detection, checkCancelled)
    } else {
        undetectedTrack(log.locs, tuning.detection, checkCancelled)
    }
    return classifyTrack(log, tuning, track, checkCancelled)
}

/** The classes, pieces and spans of the track points a detection found in [log]. */
fun classifyTrack(log: TrackLog, tuning: Tuning, track: List<TrackPoint>, checkCancelled: () -> Unit = {}): AnalysedTrack {
    val maxAge = tuning.detection.estimateMaxAge
    val moveClasses = track.mapNotNull { (it as? TrackPoint.Single)?.move }.distinct()
        .associateWith { stopClass(it.startTime, it.endTime, log.estimates, maxAge) }
    val points = track.sortedBy { it.time }.map { point ->
        checkCancelled()
        val estimate = log.estimates.matchedAt(point.time, maxAge)
        val activityClass = when (point) {
            is TrackPoint.Stationary -> stopClass(point.time, point.endTime, log.estimates, maxAge)
            is TrackPoint.Single -> point.move?.let(moveClasses::getValue) ?: estimate?.activityClass() ?: ActivityClass.UNKNOWN
        }
        AnalysedPoint(point, activityClass, estimate)
    }
    val pieces = trackPieces(
        points.size, { points[it].point.time }, { points[it].point.endTime }, { (points[it].point as? TrackPoint.Single)?.move },
        log.estimates, maxAge, tuning.detection.maxGap,
    )
    val spans = spansOfTrack(
        points.size,
        startMillis = { points[it].point.time.toEpochMilli() },
        endMillis = { points[it].point.endTime.toEpochMilli() },
        stopClass = { i -> points[i].takeIf { it.point is TrackPoint.Stationary }?.activityClass },
        pieceClass = { pieces[it].activityClass },
    )
    return AnalysedTrack(log, tuning, points, pieces, spans)
}
