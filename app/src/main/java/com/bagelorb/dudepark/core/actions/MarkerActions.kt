package com.bagelorb.dudepark.core.actions

import com.bagelorb.dudepark.core.data.ClassCorrectionRepository
import com.bagelorb.dudepark.core.data.ParkedPins
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.domain.classification.ActivityPeriod

enum class EditKind { PARKING_ADDED, PARKING_DELETED, PIN_DELETED, PERIOD_MERGED, MERGES_UNDONE }

/** How to take an edit back. */
sealed interface Undo {
    data class Parking(val markId: Long) : Undo

    /** Puts a deleted park pin back. */
    data class ParkPin(val pinId: Long) : Undo

    data class Merge(val correctionId: Long, val startMillis: Long) : Undo

    /** Nothing to take back (a deleted parking mark stays deleted). */
    data object None : Undo
}

/** What an action did, for the snackbar. */
sealed interface EditOutcome {
    /** [timeMillis] is that of the parking mark or park pin, or the start of the activity period. */
    data class Edited(val kind: EditKind, val timeMillis: Long, val undo: Undo) : EditOutcome

    /** It could not be done: read-only, or the mark or pin is gone. */
    data object Refused : EditOutcome
}

/** The edits of the action sheet and the cards: parking marks, park pins and the classes of activity periods. */
interface MarkerActions {
    suspend fun addParkingMark(timeMillis: Long, latitude: Double, longitude: Double): EditOutcome

    suspend fun deleteParkingMark(id: Long, timeMillis: Long): EditOutcome

    suspend fun deleteParkPin(id: Long, timeMillis: Long): EditOutcome

    /** Gives [period] the class [into] of a period it touches, which makes them one. */
    suspend fun mergePeriod(period: ActivityPeriod, into: ActivityClass): EditOutcome

    /** Takes back every merge inside [period]. */
    suspend fun undoMerges(period: ActivityPeriod): EditOutcome

    suspend fun undo(undo: Undo)
}

/**
 * [MarkerActions] on the parking marks, park pins and class corrections as viewed (all refuse while an export is open).
 * [onClassesChanged] is told from when on other trips may follow from the log, and [afterEdit] about every change, so it can
 * back the database up.
 */
class StoredMarkerActions(
    private val parkingMarks: ParkingMarkRepository,
    private val parkPins: ParkedPins,
    private val classCorrections: ClassCorrectionRepository,
    private val onClassesChanged: (sinceMillis: Long) -> Unit,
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

    override suspend fun mergePeriod(period: ActivityPeriod, into: ActivityClass): EditOutcome {
        val correction = classCorrections.add(period.startMillis, period.endMillis, into) ?: return EditOutcome.Refused
        onClassesChanged(period.startMillis)
        afterEdit()
        return EditOutcome.Edited(EditKind.PERIOD_MERGED, period.startMillis, Undo.Merge(correction.id, period.startMillis))
    }

    override suspend fun undoMerges(period: ActivityPeriod): EditOutcome {
        if (!classCorrections.deleteOverlapping(period.startMillis, period.endMillis)) return EditOutcome.Refused
        onClassesChanged(period.startMillis)
        afterEdit()
        return EditOutcome.Edited(EditKind.MERGES_UNDONE, period.startMillis, Undo.None)
    }

    override suspend fun undo(undo: Undo) {
        val changed = when (undo) {
            is Undo.Parking -> parkingMarks.delete(undo.markId)
            is Undo.ParkPin -> parkPins.putBack(undo.pinId)
            is Undo.Merge -> classCorrections.delete(undo.correctionId).also { if (it) onClassesChanged(undo.startMillis) }
            Undo.None -> false
        }
        if (changed) afterEdit()
    }
}
