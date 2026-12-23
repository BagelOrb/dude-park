package com.bagelorb.dudepark.feature.timeline

/** One vertical lane of the Timeline, in pixels from the left edge. */
data class Lane(val startPx: Float, val widthPx: Float) {
    val endPx: Float get() = startPx + widthPx

    operator fun contains(x: Float) = x >= startPx && x < endPx
}

/** The time gutter on the left, then the lanes Activity, Detection, Labels and Speed, the last one ending at the right edge. */
data class TimelineLayout(
    val widthPx: Float,
    val gutterPx: Float,
    val activity: Lane,
    val detection: Lane,
    val labels: Lane,
    val speed: Lane,
)

/** The lanes as they are on screen, [heightPx] tall: what turns a touch into a lane and a time. */
data class TimelineGeometry(val layout: TimelineLayout, val viewport: TimelineViewport, val heightPx: Float)

/**
 * Detection and Speed have a fixed width; Activity and Labels share what is left (Activity the larger part), with [gapPx] between lanes.
 */
fun timelineLayout(widthPx: Float, gutterPx: Float, detectionPx: Float, speedPx: Float, gapPx: Float): TimelineLayout {
    val rest = maxOf(0f, widthPx - gutterPx - detectionPx - speedPx - 3 * gapPx)
    val activity = Lane(gutterPx, rest * ACTIVITY_SHARE)
    val detection = Lane(activity.endPx + gapPx, detectionPx)
    val labels = Lane(detection.endPx + gapPx, rest * (1 - ACTIVITY_SHARE))
    val speed = Lane(labels.endPx + gapPx, speedPx)
    return TimelineLayout(widthPx, gutterPx, activity, detection, labels, speed)
}

private const val ACTIVITY_SHARE = 0.55f

/** The most height the header may take of [totalPx]: what leaves the lanes [minCanvasPx], but on a very short screen still a share. */
fun headerMaxHeight(totalPx: Float, minCanvasPx: Float): Float = maxOf(totalPx - minCanvasPx, totalPx * MIN_HEADER_SHARE)

private const val MIN_HEADER_SHARE = 0.3f
