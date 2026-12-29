package com.bagelorb.dudepark.core.actions.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.actions.MarkerEditing
import com.bagelorb.dudepark.core.actions.SelectionActions
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.domain.classification.ActivityPeriod

/**
 * What the sheet's buttons do. [onZoom] and [onShowInTimeline] belong to the screen that hosts the sheet; a screen
 * that leaves one null doesn't get the button.
 */
class SelectionSheetCallbacks(
    val onParkingMark: () -> Unit,
    val onMergePeriod: (ActivityPeriod, ActivityClass) -> Unit,
    val onUndoMerges: (ActivityPeriod) -> Unit,
    val onClose: () -> Unit,
    val onZoom: (() -> Unit)? = null,
    val onShowInTimeline: (() -> Unit)? = null,
    val onShowOnMap: (() -> Unit)? = null,
)

/** The sheet's callbacks on a screen: the edits go to [editing], the other buttons are the screen's own. */
@Composable
fun sheetCallbacks(
    editing: MarkerEditing,
    onClose: () -> Unit,
    onZoom: (() -> Unit)? = null,
    onShowInTimeline: (() -> Unit)? = null,
    onShowOnMap: (() -> Unit)? = null,
) = SelectionSheetCallbacks(
    onParkingMark = editing::markParking,
    onMergePeriod = editing::mergePeriod,
    onUndoMerges = editing::undoMerges,
    onClose = onClose,
    onZoom = onZoom,
    onShowInTimeline = onShowInTimeline,
    onShowOnMap = onShowOnMap,
)

/**
 * The action sheet of a selection, shared by the Map and the Timeline. It is a panel rather than a modal sheet, so the
 * selection can still be adjusted while it is open. [title] says what is selected; the host limits the height.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SelectionActionSheet(
    title: String,
    actions: SelectionActions,
    callbacks: SelectionSheetCallbacks,
    modifier: Modifier = Modifier,
) {
    Surface(modifier.fillMaxWidth(), tonalElevation = 3.dp) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = callbacks.onClose) { Text(stringResource(R.string.selection_close)) }
            }
            if (!actions.editable) {
                Text(stringResource(R.string.selection_read_only), style = MaterialTheme.typography.bodySmall)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (actions.canMarkParking) Action(R.string.selection_parking_mark, callbacks.onParkingMark)
                callbacks.onZoom?.let { Action(R.string.selection_zoom, it) }
                callbacks.onShowInTimeline?.let { Action(R.string.selection_show_in_timeline, it) }
                callbacks.onShowOnMap?.let { Action(R.string.timeline_show_on_map, it) }
            }
            actions.period?.let { PeriodEditButtons(it, callbacks.onMergePeriod, callbacks.onUndoMerges) }
        }
    }
}

@Composable
private fun Action(label: Int, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(stringResource(label)) }
}
