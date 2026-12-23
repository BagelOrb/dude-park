package com.bagelorb.dudepark.core.labels

import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import com.bagelorb.dudepark.domain.labels.EditContext
import com.bagelorb.dudepark.domain.labels.LabelEdits
import com.bagelorb.dudepark.domain.labels.MergeDirection

/**
 * Which actions the action sheet offers for a selection. [selectedLabel] is the label containing the selection's start; Split,
 * Merge previous and Merge next are offered only when the edit would do something.
 */
data class SelectionActions(
    /** False while an export is open: nothing can be edited. */
    val editable: Boolean,
    val canAssign: Boolean,
    val canClear: Boolean,
    /** Where *Split here* cuts: the selected loc, else the playhead; null when there is no label to split there. */
    val splitAtMillis: Long?,
    val splitLabel: Label?,
    val selectedLabel: Label?,
    val canMergePrevious: Boolean,
    val canMergeNext: Boolean,
    val canMarkParking: Boolean,
)

fun selectionActions(
    selection: Selection,
    labels: List<Label>,
    playheadMillis: Long?,
    maxGapMillis: Long,
    readOnly: Boolean,
): SelectionActions {
    val selected = LabelEdits.selectedLabel(labels, selection.startMillis)
    // Whether an edit would do something is asked of the edits themselves, so the sheet and the editor can't disagree.
    val context = EditContext(nowMillis = 0, firstFreeId = Long.MAX_VALUE / 2, maxGapMillis = maxGapMillis)
    val moment = if (selection.kind == SelectionKind.LOC) selection.startMillis else playheadMillis
    val splitLabel = moment?.let { at -> labels.firstOrNull { LabelEdits.split(labels, it, at, context) != null } }
    fun canMerge(direction: MergeDirection) = selected != null && LabelEdits.merge(labels, selected, direction, context) != null
    val editable = !readOnly
    return SelectionActions(
        editable = editable,
        canAssign = editable && selection.lengthMillis >= LabelEdits.MIN_LENGTH_MILLIS,
        canClear = editable && labels.any { it.startMillis < selection.endMillis && it.endMillis > selection.startMillis },
        splitAtMillis = moment.takeIf { editable && splitLabel != null },
        splitLabel = splitLabel.takeIf { editable },
        selectedLabel = selected,
        canMergePrevious = editable && canMerge(MergeDirection.PREVIOUS),
        canMergeNext = editable && canMerge(MergeDirection.NEXT),
        canMarkParking = editable && selection.latitude != null && selection.longitude != null,
    )
}
