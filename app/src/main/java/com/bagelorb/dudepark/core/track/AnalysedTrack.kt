package com.bagelorb.dudepark.core.track

import com.bagelorb.dudepark.core.data.OwnData
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ClassCorrection
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.classificationSettingsOf
import com.bagelorb.dudepark.core.settings.detectionSettingsOf
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import com.bagelorb.dudepark.domain.classification.Classification
import com.bagelorb.dudepark.domain.classification.ClassificationSettings
import com.bagelorb.dudepark.domain.classification.PointEvidence
import com.bagelorb.dudepark.domain.classification.classifyActivity
import com.bagelorb.dudepark.domain.detection.DetectionSettings
import com.bagelorb.dudepark.domain.detection.FittedBlocks
import com.bagelorb.dudepark.domain.detection.TrackPiece
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.detection.activityClass
import com.bagelorb.dudepark.domain.detection.detectTrack
import com.bagelorb.dudepark.domain.detection.matchedAt
import com.bagelorb.dudepark.domain.detection.trackPieces
import com.bagelorb.dudepark.domain.detection.undetectedTrack
import com.bagelorb.dudepark.domain.pins.RiddenTrack
import kotlinx.coroutines.flow.first

/** A track point with its class, as the classification gives it, and the estimate matched to its start. */
data class AnalysedPoint(val point: TrackPoint, val activityClass: ActivityClass, val estimate: ActivityEstimate?)

/** The settings the analysis depends on: a change of any other setting analyses nothing again. */
data class Tuning(val detection: DetectionSettings, val mergeStationary: Boolean, val classification: ClassificationSettings)

fun tuningOf(settings: Settings) =
    Tuning(detectionSettingsOf(settings), settings[SettingKeys.MAP_MERGE_STATIONARY], classificationSettingsOf(settings))

/**
 * The part of the log that is analysed: the [locs] and [estimates] of [window], both sorted by time. [time] is the filter the window
 * was made for, and [source] tells whose log it is (null: my own). The [corrections] are those of all time, the one made last at the end.
 */
data class TrackLog(
    val source: Any?,
    val time: TimeFilter,
    val window: TimeWindow,
    val locs: List<Loc>,
    val estimates: List<ActivityEstimate>,
    val corrections: List<ClassCorrection> = emptyList(),
)

/** Reads the part of my [own] log inside [window] once, with the estimates that [tuning] can match to its locs. */
suspend fun readTrackLog(own: OwnData, window: TimeWindow, tuning: Tuning) = TrackLog(
    source = null,
    TimeFilter.All,
    window,
    own.locs.observeBetween(window).first().sortedBy { it.time },
    own.estimates.observeBetween(window, tuning.detection.estimateMaxAge).first().sortedBy { it.time },
    own.classCorrections.observeAll().first(),
)

/**
 * What the analysis makes of a [log] with a [tuning]: the track [points] in time order, the [pieces] between each two of them and the
 * activity [periods] in time order. Compared by identity, so a new instance is a new analysis run.
 */
class AnalysedTrack(
    val log: TrackLog,
    val tuning: Tuning,
    val points: List<AnalysedPoint>,
    val pieces: List<TrackPiece>,
    private val classification: Classification,
) {
    val periods: List<ActivityPeriod> get() = classification.periods

    /** What trips are read from. */
    fun ridden() = RiddenTrack(points.map { it.point }, pieces, estimates = points.map { it.estimate?.activityClass() })

    /** What each kind of evidence says about point [index] by itself. */
    fun evidenceOf(index: Int): PointEvidence = classification.evidenceOf(index)
}

/**
 * Runs the detection and the classification over [log]; [checkCancelled] throws to abandon a run that a newer one has overtaken.
 * The track that [previous] found is taken over, and only classified again, when it is of the same locs, estimates and detection settings.
 * Otherwise the detection fits only the blocks that [fittedBlocks] doesn't hold from the runs before.
 */
fun analyseTrack(
    log: TrackLog,
    tuning: Tuning,
    previous: AnalysedTrack? = null,
    fittedBlocks: FittedBlocks = FittedBlocks(),
    checkCancelled: () -> Unit = {},
): AnalysedTrack {
    val found = previous?.takeIf {
        it.log.locs === log.locs && it.log.estimates === log.estimates &&
            it.tuning.detection == tuning.detection && it.tuning.mergeStationary == tuning.mergeStationary
    }
    val track = when {
        found != null -> found.points.map { it.point }
        tuning.mergeStationary -> detectTrack(log.locs, log.estimates, tuning.detection, fittedBlocks, checkCancelled)
        else -> undetectedTrack(log.locs, tuning.detection, checkCancelled)
    }
    return classifyTrack(log, tuning, track, checkCancelled)
}

/** The classes, pieces and periods of the track points a detection found in [log]. */
fun classifyTrack(log: TrackLog, tuning: Tuning, track: List<TrackPoint>, checkCancelled: () -> Unit = {}): AnalysedTrack {
    val inOrder = track.sortedBy { it.time }
    val classification = classifyActivity(inOrder, log.estimates, tuning.classification, log.corrections, checkCancelled)
    val points = inOrder.mapIndexed { i, point ->
        AnalysedPoint(point, classification.pointClasses[i], log.estimates.matchedAt(point.time, tuning.detection.estimateMaxAge))
    }
    return AnalysedTrack(log, tuning, points, trackPieces(inOrder, classification.pieceClasses), classification)
}
