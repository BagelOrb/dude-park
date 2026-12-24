package com.bagelorb.dudepark.core.actions

import com.bagelorb.dudepark.core.data.ParkedPins
import com.bagelorb.dudepark.core.data.ParkingMarkRepository

enum class EditKind { PARKING_ADDED, PARKING_DELETED, PIN_DELETED }

/** How to take an edit back. */
sealed interface Undo {
    data class Parking(val markId: Long) : Undo

    /** Puts a deleted park pin back. */
    data class ParkPin(val pinId: Long) : Undo

    /** Nothing to take back (a deleted parking mark stays deleted). */
    data object None : Undo
}

/** What an action did, for the snackbar. */
sealed interface EditOutcome {
    /** [timeMillis] is that of the parking mark or park pin. */
    data class Edited(val kind: EditKind, val timeMillis: Long, val undo: Undo) : EditOutcome

    /** It could not be done: read-only, or the mark or pin is gone. */
    data object Refused : EditOutcome
}

/** The edits of the action sheet and the map's cards: parking marks and park pins. */
interface MarkerActions {
    suspend fun addParkingMark(timeMillis: Long, latitude: Double, longitude: Double): EditOutcome

    suspend fun deleteParkingMark(id: Long, timeMillis: Long): EditOutcome

    suspend fun deleteParkPin(id: Long, timeMillis: Long): EditOutcome

    suspend fun undo(undo: Undo)
}

/**
 * [MarkerActions] on the parking marks and park pins as viewed (all refuse while an export is open). [afterEdit] is told about every
 * change, so it can back the database up.
 */
class StoredMarkerActions(
    private val parkingMarks: ParkingMarkRepository,
    private val parkPins: ParkedPins,
    private val afterEdit: () -> Unit,
) : MarkerActions {
    override suspend fun addParkingMark(timeMillis: Long, latitude: Double, longitude: Double): EditOutcome {
        val mark = parkingMarks.add(timeMillis, latitude, longitude, note = null) ?: return EditOutcome.Refused
        afterEdit()
        return EditOutcome.Edited(EditKind.PARKING_ADDED, timeMillis, Undo.Parking(mark.id))
    }

    override suspend fun deleteParkingMark(id: Long, timeMillis: Long): EditOutcome {
        if (!parkingMarks.delete(id)) return EditOutcome.Refused
        afterEdit()
        return EditOutcome.Edited(EditKind.PARKING_DELETED, timeMillis, Undo.None)
    }

    override suspend fun deleteParkPin(id: Long, timeMillis: Long): EditOutcome {
        if (!parkPins.remove(id)) return EditOutcome.Refused
        afterEdit()
        return EditOutcome.Edited(EditKind.PIN_DELETED, timeMillis, Undo.ParkPin(id))
    }

    override suspend fun undo(undo: Undo) {
        val changed = when (undo) {
            is Undo.Parking -> parkingMarks.delete(undo.markId)
            is Undo.ParkPin -> parkPins.putBack(undo.pinId)
            Undo.None -> false
        }
        if (changed) afterEdit()
    }
}
