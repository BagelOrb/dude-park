package com.bagelorb.dudepark.core.selection

/**
 * What a selection was made from. [LOC] is one loc's moment, [STOP] a stationary period, [LINE] a piece of track, [MOVE] a Move segment,
 * [RANGE] a dragged range.
 */
enum class SelectionKind { LOC, STOP, LINE, MOVE, RANGE }

/**
 * A selected period `[startMillis, endMillis]` (equal for a loc); [latitude]/[longitude] is the place of a loc or a stop and
 * [accuracyMeters] how accurate that is, and [tappedMillis] about when the user was where the line was tapped: a Move can be of
 * several activity periods.
 */
data class Selection(
    val startMillis: Long,
    val endMillis: Long,
    val kind: SelectionKind,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val tappedMillis: Long? = null,
    val accuracyMeters: Float? = null,
) {
    val lengthMillis: Long get() = endMillis - startMillis
}
