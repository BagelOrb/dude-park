package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.labels.EditOutcome
import com.bagelorb.dudepark.core.labels.LabelActions
import com.bagelorb.dudepark.core.labels.Undo
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.domain.labels.MergeDirection

/** [LabelActions] that change nothing: every call is noted in [calls] and ends in [outcome]. */
class FakeLabelActions(var outcome: EditOutcome = EditOutcome.Unchanged) : LabelActions {
    sealed interface Call {
        data class Assign(val startMillis: Long, val endMillis: Long, val labelClass: LabelClass, val note: String?) : Call

        data class Clear(val startMillis: Long, val endMillis: Long) : Call

        data class Split(val labelId: Long, val atMillis: Long) : Call

        data class Merge(val labelId: Long, val direction: MergeDirection) : Call

        data class Resize(val labelId: Long, val startMillis: Long, val endMillis: Long) : Call

        data class MoveBoundary(val leftId: Long, val rightId: Long, val atMillis: Long) : Call

        data class AddParkingMark(val timeMillis: Long, val latitude: Double, val longitude: Double) : Call

        data class DeleteParkingMark(val id: Long, val timeMillis: Long) : Call

        data class DeleteParkPin(val id: Long, val timeMillis: Long) : Call

        data class Undid(val undo: Undo) : Call
    }

    val calls = mutableListOf<Call>()

    private fun note(call: Call): EditOutcome {
        calls += call
        return outcome
    }

    override suspend fun assign(startMillis: Long, endMillis: Long, labelClass: LabelClass, note: String?) = note(Call.Assign(startMillis, endMillis, labelClass, note))

    override suspend fun clear(startMillis: Long, endMillis: Long) = note(Call.Clear(startMillis, endMillis))

    override suspend fun split(labelId: Long, atMillis: Long) = note(Call.Split(labelId, atMillis))

    override suspend fun merge(labelId: Long, direction: MergeDirection) = note(Call.Merge(labelId, direction))

    override suspend fun resize(labelId: Long, startMillis: Long, endMillis: Long) = note(Call.Resize(labelId, startMillis, endMillis))

    override suspend fun moveBoundary(leftId: Long, rightId: Long, atMillis: Long) = note(Call.MoveBoundary(leftId, rightId, atMillis))

    override suspend fun addParkingMark(timeMillis: Long, latitude: Double, longitude: Double) = note(Call.AddParkingMark(timeMillis, latitude, longitude))

    override suspend fun deleteParkingMark(id: Long, timeMillis: Long) = note(Call.DeleteParkingMark(id, timeMillis))

    override suspend fun deleteParkPin(id: Long, timeMillis: Long) = note(Call.DeleteParkPin(id, timeMillis))

    override suspend fun undo(undo: Undo) {
        calls += Call.Undid(undo)
    }
}
