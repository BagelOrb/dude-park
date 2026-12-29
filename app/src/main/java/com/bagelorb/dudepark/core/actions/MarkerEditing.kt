package com.bagelorb.dudepark.core.actions

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.selection.SelectionStore
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/**
 * A screen's edits of parking marks, park pins and activity periods, some of them at the shared selection: each runs [actions] in
 * [scope]. Each ViewModel has its own, so only the screen that edited shows the outcome.
 */
class MarkerEditing(private val actions: MarkerActions, private val selections: SelectionStore, private val scope: CoroutineScope) {
    private val results = MutableSharedFlow<EditOutcome>(extraBufferCapacity = 8)

    /** How each edit ended, for the snackbar. */
    val outcomes: SharedFlow<EditOutcome> = results.asSharedFlow()

    /** A parking mark at the start and place of the selection; nothing without a selection. */
    fun markParking() {
        val selection = selections.selection.value ?: return
        val latitude = selection.latitude
        val longitude = selection.longitude
        edit {
            if (latitude == null || longitude == null) {
                EditOutcome.Refused
            } else {
                actions.addParkingMark(selection.startMillis, LatLon(latitude, longitude, selection.accuracyMeters))
            }
        }
    }

    fun deleteParkingMark(mark: ParkingMark) = edit { actions.deleteParkingMark(mark.id, mark.timeMillis) }

    fun deleteParkPin(pin: ParkPin) = edit { actions.deleteParkPin(pin.id, pin.timeMillis) }

    fun mergePeriod(period: ActivityPeriod, into: ActivityClass) = edit { actions.mergePeriod(period, into) }

    fun undoMerges(period: ActivityPeriod) = edit { actions.undoMerges(period) }

    /** Takes an edit back; this has no outcome of its own. */
    fun undo(undo: Undo) {
        scope.launch { actions.undo(undo) }
    }

    private fun edit(block: suspend () -> EditOutcome) {
        scope.launch { results.emit(block()) }
    }
}
