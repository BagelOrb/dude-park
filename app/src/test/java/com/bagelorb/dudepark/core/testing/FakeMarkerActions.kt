package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.actions.EditOutcome
import com.bagelorb.dudepark.core.actions.MarkerActions
import com.bagelorb.dudepark.core.actions.Undo
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.domain.classification.ActivityPeriod

/** [MarkerActions] that change nothing: every call is noted in [calls] and ends in [outcome]. */
class FakeMarkerActions(var outcome: EditOutcome = EditOutcome.Refused) : MarkerActions {
    sealed interface Call {
        data class AddParkingMark(val timeMillis: Long, val latitude: Double, val longitude: Double) : Call

        data class DeleteParkingMark(val id: Long, val timeMillis: Long) : Call

        data class DeleteParkPin(val id: Long, val timeMillis: Long) : Call

        data class MergePeriod(val period: ActivityPeriod, val into: ActivityClass) : Call

        data class UndoMerges(val period: ActivityPeriod) : Call

        data class Undid(val undo: Undo) : Call
    }

    val calls = mutableListOf<Call>()

    private fun note(call: Call): EditOutcome {
        calls += call
        return outcome
    }

    override suspend fun addParkingMark(timeMillis: Long, latitude: Double, longitude: Double) =
        note(Call.AddParkingMark(timeMillis, latitude, longitude))

    override suspend fun deleteParkingMark(id: Long, timeMillis: Long) = note(Call.DeleteParkingMark(id, timeMillis))

    override suspend fun deleteParkPin(id: Long, timeMillis: Long) = note(Call.DeleteParkPin(id, timeMillis))

    override suspend fun mergePeriod(period: ActivityPeriod, into: ActivityClass) = note(Call.MergePeriod(period, into))

    override suspend fun undoMerges(period: ActivityPeriod) = note(Call.UndoMerges(period))

    override suspend fun undo(undo: Undo) {
        calls += Call.Undid(undo)
    }
}
