package com.bagelorb.dudepark.core.actions

import com.bagelorb.dudepark.core.selection.Selection

/** Which actions the action sheet offers for a selection. */
data class SelectionActions(
    /** False while an export is open: nothing can be edited. */
    val editable: Boolean,
    val canMarkParking: Boolean,
)

fun selectionActions(selection: Selection, readOnly: Boolean): SelectionActions = SelectionActions(
    editable = !readOnly,
    canMarkParking = !readOnly && selection.latitude != null && selection.longitude != null,
)
