package com.bagelorb.dudepark.core.actions.ui

import android.content.Context
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.actions.EditKind
import com.bagelorb.dudepark.core.actions.EditOutcome
import com.bagelorb.dudepark.core.actions.Undo
import com.bagelorb.dudepark.core.selection.Selection
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

/** "Parking mark added at 14:02 · Undo" after each edit of the action sheet or of a card. */
@Composable
fun EditSnackbar(edits: Flow<EditOutcome>, host: SnackbarHostState, onUndo: (Undo) -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(edits, host) {
        val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(ZoneId.systemDefault())
        fun at(millis: Long) = time.format(Instant.ofEpochMilli(millis))
        edits.collectLatest { outcome ->
            val message = messageOf(context, outcome, ::at)
            val undo = (outcome as? EditOutcome.Edited)?.undo?.takeIf { it != Undo.None }
            val undoLabel = undo?.let { context.getString(R.string.map_edit_undo) }
            val result = host.showSnackbar(message, undoLabel, duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed && undo != null) onUndo(undo)
        }
    }
}

private fun messageOf(context: Context, outcome: EditOutcome, at: (Long) -> String): String = when (outcome) {
    EditOutcome.Refused -> context.getString(R.string.map_edit_refused)
    is EditOutcome.Edited -> when (outcome.kind) {
        EditKind.PARKING_ADDED -> context.getString(R.string.map_edit_parking_added, at(outcome.timeMillis))
        EditKind.PARKING_DELETED -> context.getString(R.string.map_edit_parking_deleted)
        EditKind.PIN_DELETED -> context.getString(R.string.map_edit_pin_deleted)
        EditKind.PERIOD_MERGED -> context.getString(R.string.map_edit_period_merged)
        EditKind.MERGES_UNDONE -> context.getString(R.string.map_edit_merges_undone)
    }
}

private val TITLE_TIME = DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault())

/** "14:02:00 – 14:31:00", or the moment itself for a loc: the sheet's title. */
fun selectionTitle(selection: Selection): String {
    val start = TITLE_TIME.format(Instant.ofEpochMilli(selection.startMillis))
    return if (selection.lengthMillis == 0L) start else "$start – ${TITLE_TIME.format(Instant.ofEpochMilli(selection.endMillis))}"
}
