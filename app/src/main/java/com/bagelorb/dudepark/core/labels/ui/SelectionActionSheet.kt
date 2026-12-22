package com.bagelorb.dudepark.core.labels.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.labels.LabelEditing
import com.bagelorb.dudepark.core.labels.SelectionActions
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.ui.label
import com.bagelorb.dudepark.domain.labels.MergeDirection

/**
 * What the sheet's buttons do. [onZoom] and [onShowInTimeline] belong to the screen that hosts the sheet; a screen
 * that leaves one null doesn't get the button.
 */
class SelectionSheetCallbacks(
    val onAssign: (LabelClass, note: String?) -> Unit,
    val onSplit: (labelId: Long, atMillis: Long) -> Unit,
    val onMergePrevious: (labelId: Long) -> Unit,
    val onMergeNext: (labelId: Long) -> Unit,
    val onClearLabel: () -> Unit,
    val onParkingMark: () -> Unit,
    val onClose: () -> Unit,
    val onZoom: (() -> Unit)? = null,
    val onShowInTimeline: (() -> Unit)? = null,
    val onShowOnMap: (() -> Unit)? = null,
)

/** The sheet's callbacks on a screen: the edits go to [editing], the other buttons are the screen's own. */
@Composable
fun sheetCallbacks(
    editing: LabelEditing,
    onClose: () -> Unit,
    onZoom: (() -> Unit)? = null,
    onShowInTimeline: (() -> Unit)? = null,
    onShowOnMap: (() -> Unit)? = null,
) = SelectionSheetCallbacks(
    onAssign = editing::assign,
    onSplit = editing::split,
    onMergePrevious = { editing.merge(it, MergeDirection.PREVIOUS) },
    onMergeNext = { editing.merge(it, MergeDirection.NEXT) },
    onClearLabel = editing::clearLabel,
    onParkingMark = editing::markParking,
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
    /** What is selected; the note starts afresh when it changes. */
    selectionKey: Any? = null,
) {
    // Another selection starts with the note of its own label, or none.
    var note by remember(selectionKey, actions.selectedLabel?.id) { mutableStateOf(actions.selectedLabel?.note.orEmpty()) }
    Surface(modifier.fillMaxWidth(), tonalElevation = 3.dp) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = callbacks.onClose) { Text(stringResource(R.string.selection_close)) }
            }
            if (!actions.editable) {
                Text(stringResource(R.string.selection_read_only), style = MaterialTheme.typography.bodySmall)
            }
            if (actions.canAssign) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LabelClass.entries.forEach { labelClass ->
                        AssistChip(
                            onClick = { callbacks.onAssign(labelClass, note.takeIf { it.isNotBlank() }) },
                            label = { Text(stringResource(labelClass.activityClass.label())) },
                        )
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.selection_note)) },
                    singleLine = true,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val split = actions.splitLabel
                val splitAt = actions.splitAtMillis
                if (split != null && splitAt != null) Action(R.string.selection_split) { callbacks.onSplit(split.id, splitAt) }
                actions.selectedLabel?.let { selected ->
                    if (actions.canMergePrevious) Action(R.string.selection_merge_previous) { callbacks.onMergePrevious(selected.id) }
                    if (actions.canMergeNext) Action(R.string.selection_merge_next) { callbacks.onMergeNext(selected.id) }
                }
                if (actions.canClear) Action(R.string.selection_clear_label, callbacks.onClearLabel)
                if (actions.canMarkParking) Action(R.string.selection_parking_mark, callbacks.onParkingMark)
                callbacks.onZoom?.let { Action(R.string.selection_zoom, it) }
                callbacks.onShowInTimeline?.let { Action(R.string.selection_show_in_timeline, it) }
                callbacks.onShowOnMap?.let { Action(R.string.timeline_show_on_map, it) }
            }
        }
    }
}

@Composable
private fun Action(label: Int, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(stringResource(label)) }
}
