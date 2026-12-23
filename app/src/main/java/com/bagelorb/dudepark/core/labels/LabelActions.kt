package com.bagelorb.dudepark.core.labels

import com.bagelorb.dudepark.core.data.ParkedPins
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.domain.labels.LabelDiff
import com.bagelorb.dudepark.domain.labels.MergeDirection

enum class EditKind { ASSIGNED, CLEARED, SPLIT, MERGED, RESIZED, MOVED, PARKING_ADDED, PARKING_DELETED, PIN_DELETED }

/** How to take an edit back. */
sealed interface Undo {
    /** The label editor's undo stack. */
    data object Labels : Undo

    data class Parking(val markId: Long) : Undo

    /** Puts a deleted park pin back. */
    data class ParkPin(val pinId: Long) : Undo

    /** Nothing to take back (a deleted parking mark stays deleted). */
    data object None : Undo
}

/** What an action did, for the snackbar. */
sealed interface EditOutcome {
    data class Edited(
        val kind: EditKind,
        val startMillis: Long,
        val endMillis: Long,
        val labelClass: LabelClass?,
        val undo: Undo,
    ) : EditOutcome

    /** The edit changes nothing. */
    data object Unchanged : EditOutcome

    /** The editor refused it: read-only, too short, or the label is gone. */
    data object Refused : EditOutcome
}

/** The edits of the action sheet and the map's cards: labels, parking marks and park pins. */
interface LabelActions {
    suspend fun assign(startMillis: Long, endMillis: Long, labelClass: LabelClass, note: String?): EditOutcome

    suspend fun clear(startMillis: Long, endMillis: Long): EditOutcome

    suspend fun split(labelId: Long, atMillis: Long): EditOutcome

    suspend fun merge(labelId: Long, direction: MergeDirection): EditOutcome

    suspend fun resize(labelId: Long, startMillis: Long, endMillis: Long): EditOutcome

    suspend fun moveBoundary(leftId: Long, rightId: Long, atMillis: Long): EditOutcome

    suspend fun addParkingMark(timeMillis: Long, latitude: Double, longitude: Double): EditOutcome

    suspend fun deleteParkingMark(id: Long, timeMillis: Long): EditOutcome

    suspend fun deleteParkPin(id: Long, timeMillis: Long): EditOutcome

    suspend fun undo(undo: Undo)
}

/**
 * [LabelActions] on the stored data: labels through the [editor], parking marks and park pins as viewed (all refuse while an export
 * is open). [afterEdit] is told about every change, so it can back the database up.
 */
class StoredLabelActions(
    private val editor: LabelEditor,
    private val parkingMarks: ParkingMarkRepository,
    private val parkPins: ParkedPins,
    private val afterEdit: () -> Unit,
) : LabelActions {
    override suspend fun assign(startMillis: Long, endMillis: Long, labelClass: LabelClass, note: String?): EditOutcome =
        outcome(editor.assign(startMillis, endMillis, labelClass, note), EditKind.ASSIGNED, startMillis, endMillis, labelClass)

    override suspend fun clear(startMillis: Long, endMillis: Long): EditOutcome =
        outcome(editor.clear(startMillis, endMillis), EditKind.CLEARED, startMillis, endMillis)

    override suspend fun split(labelId: Long, atMillis: Long): EditOutcome =
        outcome(editor.split(labelId, atMillis), EditKind.SPLIT, atMillis, atMillis)

    override suspend fun merge(labelId: Long, direction: MergeDirection): EditOutcome {
        val diff = editor.merge(labelId, direction)
        val merged = diff?.updated?.firstOrNull()?.new
        return outcome(diff, EditKind.MERGED, merged?.startMillis ?: 0, merged?.endMillis ?: 0, merged?.labelClass)
    }

    override suspend fun resize(labelId: Long, startMillis: Long, endMillis: Long): EditOutcome {
        val diff = editor.resize(labelId, startMillis, endMillis)
        val resized = diff?.updated?.firstOrNull { it.new.id == labelId }?.new
        return outcome(diff, EditKind.RESIZED, resized?.startMillis ?: startMillis, resized?.endMillis ?: endMillis, resized?.labelClass)
    }

    override suspend fun moveBoundary(leftId: Long, rightId: Long, atMillis: Long): EditOutcome =
        outcome(editor.moveBoundary(leftId, rightId, atMillis), EditKind.MOVED, atMillis, atMillis)

    override suspend fun addParkingMark(timeMillis: Long, latitude: Double, longitude: Double): EditOutcome {
        val mark = parkingMarks.add(timeMillis, latitude, longitude, note = null) ?: return EditOutcome.Refused
        afterEdit()
        return EditOutcome.Edited(EditKind.PARKING_ADDED, timeMillis, timeMillis, null, Undo.Parking(mark.id))
    }

    override suspend fun deleteParkingMark(id: Long, timeMillis: Long): EditOutcome {
        if (!parkingMarks.delete(id)) return EditOutcome.Refused
        afterEdit()
        return EditOutcome.Edited(EditKind.PARKING_DELETED, timeMillis, timeMillis, null, Undo.None)
    }

    override suspend fun deleteParkPin(id: Long, timeMillis: Long): EditOutcome {
        if (!parkPins.remove(id)) return EditOutcome.Refused
        afterEdit()
        return EditOutcome.Edited(EditKind.PIN_DELETED, timeMillis, timeMillis, null, Undo.ParkPin(id))
    }

    override suspend fun undo(undo: Undo) {
        val changed = when (undo) {
            Undo.Labels -> editor.undo() != null
            is Undo.Parking -> parkingMarks.delete(undo.markId)
            is Undo.ParkPin -> parkPins.putBack(undo.pinId)
            Undo.None -> false
        }
        if (changed) afterEdit()
    }

    private fun outcome(diff: LabelDiff?, kind: EditKind, startMillis: Long, endMillis: Long, labelClass: LabelClass? = null): EditOutcome =
        when {
            diff == null -> EditOutcome.Refused
            diff.isEmpty -> EditOutcome.Unchanged
            else -> EditOutcome.Edited(kind, startMillis, endMillis, labelClass, Undo.Labels).also { afterEdit() }
        }
}
