package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.Loc
import java.time.Duration
import kotlin.math.cos

/**
 * Explains the [locs] (the shown ones: hidden locs are set apart before) as [TrackSegment]s, ordered by start time; a Lone loc within a
 * segment's time span follows that segment (docs/specs/track-segmentation.md).
 *
 * The locs are sorted by time (keeping the input order of equal times). A loc is fitted when its accuracy is usable (above 0 and at most
 * [DetectionSettings.maxJoinAccuracyMeters]) and its time differs from the previous fitted loc's; every other loc is Lone. The fitted
 * locs are cut into blocks at gaps of more than [DetectionSettings.maxGap], and each block is split into Stops of at least
 * [DetectionSettings.minStopLocs] locs and Moves of at least 3 from the posterior over all segmentations ([fitBlock]), O(m²) for m locs.
 * A block of fewer than 3 locs gives Lone locs. A block that [fittedBlocks] holds from a run before is not fitted again.
 * [checkCancelled] is called throughout the program, from several threads, and may throw to abandon it.
 */
fun segmentTrack(
    locs: List<Loc>,
    settings: DetectionSettings,
    fittedBlocks: FittedBlocks = FittedBlocks(),
    checkCancelled: () -> Unit = {},
): List<TrackSegment> {
    val blocks = mutableListOf<MutableList<Loc>>()
    val lone = mutableListOf<TrackSegment>()
    var previous: Loc? = null
    for (loc in locs.sortedBy { it.time }) {
        val before = previous
        if (!loc.hasUsableAccuracy(settings) || before?.time == loc.time) {
            lone += TrackSegment.Lone(loc)
        } else {
            if (before == null || Duration.between(before.time, loc.time) > settings.maxGap) blocks += mutableListOf<Loc>()
            blocks.last() += loc
            previous = loc
        }
    }

    val priors = SegmentationPriors(
        settings.walkingSpeedMetersPerMinute.toDouble(),
        settings.positionReachMinutes.toDouble(),
        settings.minStopLocs,
    )
    val fitted = fittedBlocks.segmentsOf(blocks, priors) { segmentBlock(it, priors, checkCancelled) }
    // Stable: at equal times a segment of a block stays before a Lone loc set apart from it.
    return (fitted + lone).sortedBy { it.locs.first().time }
}

/** Whether the loc has an accuracy above 0 and at most [DetectionSettings.maxJoinAccuracyMeters]: only such locs are fitted. */
private fun Loc.hasUsableAccuracy(settings: DetectionSettings): Boolean =
    accuracyMeters?.let { it > 0f && it <= settings.maxJoinAccuracyMeters } == true

/**
 * The segments of one block: its positions in metres east and north of its first loc (equirectangular) and its times in minutes from it.
 */
private fun segmentBlock(locs: List<Loc>, priors: SegmentationPriors, checkCancelled: () -> Unit): List<TrackSegment> {
    val origin = locs.first()
    val eastPerDegree = METERS_PER_DEGREE * cos(Math.toRadians(origin.latitude))
    val fit = fitBlock(
        DoubleArray(locs.size) { (locs[it].longitude - origin.longitude) * eastPerDegree },
        DoubleArray(locs.size) { (locs[it].latitude - origin.latitude) * METERS_PER_DEGREE },
        DoubleArray(locs.size) { Duration.between(origin.time, locs[it].time).toMillis() / MILLIS_PER_MINUTE },
        DoubleArray(locs.size) { sigmaFromAccuracy(requireNotNull(locs[it].accuracyMeters).toDouble()) },
        priors,
        checkCancelled,
    )
    if (fit.segments.isEmpty()) return locs.map { TrackSegment.Lone(it) }
    return fit.segments.map {
        val run = locs.subList(it.first, it.end).toList()
        if (it.isMove) TrackSegment.Move(run, it.eastMetersPerMinute, it.northMetersPerMinute) else TrackSegment.Stop(run)
    }
}

private const val MILLIS_PER_MINUTE = 60_000.0

/** Metres per degree of latitude (and of longitude at the equator), on the same sphere as [distanceMeters]. */
private val METERS_PER_DEGREE = Math.PI / 180 * EARTH_RADIUS_METERS
