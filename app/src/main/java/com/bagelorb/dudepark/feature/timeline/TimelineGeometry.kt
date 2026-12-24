package com.bagelorb.dudepark.feature.timeline

/** The agenda as it is on screen, [heightPx] tall with the hours in a gutter [gutterPx] wide: what turns a touch into a time. */
data class TimelineGeometry(val gutterPx: Float, val viewport: TimelineViewport, val heightPx: Float)

/** The most height the header may take of [totalPx]: what leaves the agenda [minCanvasPx], but on a very short screen still a share. */
fun headerMaxHeight(totalPx: Float, minCanvasPx: Float): Float = maxOf(totalPx - minCanvasPx, totalPx * MIN_HEADER_SHARE)

private const val MIN_HEADER_SHARE = 0.3f
