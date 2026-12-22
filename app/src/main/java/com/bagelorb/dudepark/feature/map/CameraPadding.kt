package com.bagelorb.dudepark.feature.map

/**
 * Where the camera centres while the action sheet lies over the bottom of the map. MapLibre keeps a camera padding once set, so
 * it follows the sheet: [cameraBottomPadding] while it is open, zero when it closes. All lengths are pixels, y downwards.
 */

/** The action sheet over a map: at most [sheetHeight] high, [gap] above the bottom. */
data class SheetCover(val sheetHeight: Float, val gap: Float) {
    val covered: Float get() = sheetHeight + gap
}

/**
 * The sheet covers at most half of a map [mapHeight] high, its [gap] (which keeps the attribution in view) included. On a short
 * map the gap shrinks first, so the sheet keeps [minSheet] as long as half the map allows it.
 */
fun sheetCover(mapHeight: Float, maxSheet: Float, gap: Float, minSheet: Float): SheetCover {
    val covered = minOf(maxSheet + gap, mapHeight / 2)
    val keptGap = (covered - minSheet).coerceIn(0f, gap)
    return SheetCover(covered - keptGap, keptGap)
}

fun cameraBottomPadding(sheetOpen: Boolean, cover: SheetCover): Float = if (sheetOpen) cover.covered else 0f

/** The y at which the camera's target is shown. */
fun centreY(mapHeight: Float, bottomPadding: Float): Float = (mapHeight - bottomPadding) / 2

/** The margin around a fitted track: [wanted], less when the uncovered map is too small to spare it. */
fun fitMargin(width: Float, height: Float, bottomPadding: Float, wanted: Int): Int =
    minOf(wanted.toFloat(), minOf(width, height - bottomPadding) / 4).coerceAtLeast(0f).toInt()

/**
 * How far up (negative: down) a tapped place at [y] must move to be [margin] clear of the top cards, [topCovered] high, and of
 * the sheet, which covers the bottom [covered]. Without room for both margins it goes to the middle of what the sheet leaves;
 * a map covered altogether is not moved.
 */
fun tapShift(y: Float, mapHeight: Float, covered: Float, topCovered: Float, margin: Float): Float {
    val sheetTop = mapHeight - covered
    if (sheetTop <= 0f) return 0f
    val highest = topCovered + margin
    val lowest = sheetTop - margin
    val target = if (highest <= lowest) y.coerceIn(highest, lowest) else sheetTop / 2
    return y - target
}
