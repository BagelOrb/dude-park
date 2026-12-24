package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.estimateFor
import com.bagelorb.dudepark.core.track.AnalysedTrack
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import com.bagelorb.dudepark.domain.classification.PointEvidence
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.detection.distanceMeters
import java.time.Duration
import java.time.Instant

/** Everything stored about one loc, its matched activity estimate, and how far the neighbouring locs are. */
data class LocInspection(
    val loc: Loc,
    val estimate: ActivityEstimate?,
    val estimateAge: Duration?,
    val previousMeters: Double?,
    val sincePrevious: Duration?,
    val nextMeters: Double?,
    val untilNext: Duration?,
    /** What the classification says of the loc; null without a track. */
    val activity: LocActivity? = null,
)

/** The class of a loc, the activity period it is in (null for a loc that is in none) and what each kind of evidence says by itself. */
data class LocActivity(val activityClass: ActivityClass, val period: ActivityPeriod?, val evidence: PointEvidence)

/** The activity of the single loc at [time] in [track]; null if it is not a point of it. */
fun locActivity(track: AnalysedTrack, time: Instant): LocActivity? {
    val index = track.points.indexOfFirst { it.point is TrackPoint.Single && it.point.time == time }
    if (index < 0) return null
    val activityClass = track.points[index].activityClass
    val millis = time.toEpochMilli()
    val period = track.periods.firstOrNull { it.activityClass == activityClass && millis >= it.startMillis && millis <= it.endMillis }
    return LocActivity(activityClass, period, track.evidenceOf(index))
}

/** The loc at [time] in [locs] (oldest first), or null if there is none. */
fun inspectLoc(
    locs: List<Loc>,
    time: Instant,
    estimates: List<ActivityEstimate>,
    maxAge: Duration,
    track: AnalysedTrack? = null,
): LocInspection? {
    val index = locs.indexOfFirst { it.time == time }
    if (index < 0) return null
    val loc = locs[index]
    val estimate = estimateFor(loc.time, estimates, maxAge)
    val previous = locs.getOrNull(index - 1)
    val next = locs.getOrNull(index + 1)
    fun metres(other: Loc) = distanceMeters(loc.latitude, loc.longitude, other.latitude, other.longitude)
    return LocInspection(
        loc, estimate, estimate?.let { Duration.between(it.time, loc.time) },
        previous?.let(::metres), previous?.let { Duration.between(it.time, loc.time) },
        next?.let(::metres), next?.let { Duration.between(loc.time, it.time) },
        track?.let { locActivity(it, time) },
    )
}
