package com.bagelorb.dudepark.core.labels

import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import com.bagelorb.dudepark.core.selection.SelectionStore
import com.bagelorb.dudepark.domain.labels.MergeDirection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/**
 * A screen's edits of the shared selection: each runs [actions] in [scope], and what must stay selected afterwards is selected in
 * [selections]. Each ViewModel has its own, so only the screen that edited shows the outcome.
 */
class LabelEditing(private val actions: LabelActions, private val selections: SelectionStore, private val scope: CoroutineScope) {
    private val results = MutableSharedFlow<EditOutcome>(extraBufferCapacity = 8)

    /** How each edit ended, for the snackbar. */
    val outcomes: SharedFlow<EditOutcome> = results.asSharedFlow()

    fun assign(labelClass: LabelClass, note: String?) = editSelection { actions.assign(it.startMillis, it.endMillis, labelClass, note) }

    fun clearLabel() = editSelection { actions.clear(it.startMillis, it.endMillis) }

    fun markParking() = editSelection {
        val latitude = it.latitude
        val longitude = it.longitude
        if (latitude == null || longitude == null) EditOutcome.Refused else actions.addParkingMark(it.startMillis, latitude, longitude)
    }

    fun split(labelId: Long, atMillis: Long) = edit { actions.split(labelId, atMillis) }

    fun merge(labelId: Long, direction: MergeDirection) = edit { actions.merge(labelId, direction) }

    /** A label's edge was dragged; the label stays selected, so it can be dragged again. */
    fun resize(label: Label, startMillis: Long, endMillis: Long) = edit {
        actions.resize(label.id, startMillis, endMillis).also {
            if (it is EditOutcome.Edited) selections.select(Selection(it.startMillis, it.endMillis, SelectionKind.RANGE))
        }
    }

    /** The boundary of two labels was dragged; the one that was selected stays selected. */
    fun moveBoundary(before: Label, after: Label, atMillis: Long) {
        val start = selections.selection.value?.startMillis
        edit {
            actions.moveBoundary(before.id, after.id, atMillis).also {
                if (it !is EditOutcome.Edited || start == null) return@also
                if (start >= before.startMillis && start < before.endMillis) {
                    selections.select(Selection(before.startMillis, atMillis, SelectionKind.RANGE))
                } else if (start >= after.startMillis && start < after.endMillis) {
                    selections.select(Selection(atMillis, after.endMillis, SelectionKind.RANGE))
                }
            }
        }
    }

    fun deleteParkingMark(mark: ParkingMark) = edit { actions.deleteParkingMark(mark.id, mark.timeMillis) }

    fun deleteParkPin(pin: ParkPin) = edit { actions.deleteParkPin(pin.id, pin.timeMillis) }

    /** Takes an edit back; this has no outcome of its own. */
    fun undo(undo: Undo) {
        scope.launch { actions.undo(undo) }
    }

    private fun editSelection(block: suspend (Selection) -> EditOutcome) {
        val selection = selections.selection.value ?: return
        edit { block(selection) }
    }

    private fun edit(block: suspend () -> EditOutcome) {
        scope.launch { results.emit(block()) }
    }
}
