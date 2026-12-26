package com.bagelorb.dudepark.core.actions

import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import com.bagelorb.dudepark.core.track.AnalysedTrack
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import com.bagelorb.dudepark.domain.classification.PeriodEdits
import com.bagelorb.dudepark.domain.classification.periodEdits

/** Which actions the action sheet offers for a selection. */
data class SelectionActions(
    /** False while an export is open: nothing can be edited. */
    val editable: Boolean,
    val canMarkParking: Boolean,
    /** What can be done to the activity period the selection is in; null when that is nothing, or it is in none. */
    val period: PeriodEdits? = null,
)

/** The actions for [selection] on [track] (null: not read yet). */
fun selectionActions(selection: Selection, readOnly: Boolean, track: AnalysedTrack?): SelectionActions = SelectionActions(
    editable = !readOnly,
    canMarkParking = !readOnly && selection.latitude != null && selection.longitude != null,
    period = track?.takeUnless { readOnly }?.let { shown -> shown.periodOf(selection)?.let(shown::editsOf) },
)

/** How the user can correct [period] of this track; null when they can't. */
fun AnalysedTrack.editsOf(period: ActivityPeriod): PeriodEdits? = periodEdits(period, periods, log.corrections)

/**
 * The period that holds the whole [selection], or the tapped piece of a line. Of two that share the moment of a loc it is the one with
 * the class of the loc.
 */
private fun AnalysedTrack.periodOf(selection: Selection): ActivityPeriod? {
    val from = selection.tappedMillis ?: selection.startMillis
    val to = selection.tappedMillis ?: selection.endMillis
    val holding = periods.filter { from >= it.startMillis && to <= it.endMillis }
    if (holding.size < 2 || selection.kind != SelectionKind.LOC) return holding.firstOrNull()
    val shown = points.firstOrNull { it.point.time.toEpochMilli() == from }?.activityClass
    return holding.firstOrNull { it.activityClass == shown } ?: holding.first()
}
