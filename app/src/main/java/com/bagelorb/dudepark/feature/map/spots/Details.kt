package com.bagelorb.dudepark.feature.map.spots

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.ui.rememberBitmap
import com.bagelorb.dudepark.domain.spots.ParkingSpot

/** What can be added to a parking. */
class DetailsEdits(
    val onMove: () -> Unit,
    val onUndoMove: () -> Unit,
    val onNote: (String) -> Unit,
    val onRemovePhoto: () -> Unit,
    val picker: PicturePicker,
)

/** The note and the photo of the parking at [spot]. */
@Composable
internal fun Details(state: DetailsUiState, spot: ParkingSpot, edits: DetailsEdits) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.movedFrom != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.details_moved))
                TextButton(onClick = edits.onUndoMove) { Text(stringResource(R.string.map_edit_undo)) }
            }
        }
        Note(spot.note.orEmpty(), edits.onNote)
        Photo(state, edits)
    }
}

@Composable
private fun Note(note: String, onNote: (String) -> Unit) {
    // What is typed is kept here: the stored note comes back later, and without the space one has just typed.
    var typed by rememberSaveable { mutableStateOf(note) }
    OutlinedTextField(
        value = typed,
        onValueChange = {
            typed = it
            onNote(it)
        },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.details_note)) },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Photo(state: DetailsUiState, edits: DetailsEdits) {
    state.photo?.let { rememberBitmap(it) }?.let { PhotoImage(it) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = edits.picker.take) { Text(stringResource(R.string.details_photo_take)) }
        TextButton(onClick = edits.picker.choose) { Text(stringResource(R.string.details_photo_choose)) }
        if (state.photo != null) TextButton(onClick = edits.onRemovePhoto) { Text(stringResource(R.string.details_photo_remove)) }
    }
    if (state.isPhotoRefused) Text(stringResource(R.string.vehicle_picture_refused), color = MaterialTheme.colorScheme.error)
}

/** The photo, and over the whole screen once tapped. */
@Composable
private fun PhotoImage(photo: ImageBitmap) {
    val description = stringResource(R.string.details_photo)
    var isLarge by rememberSaveable { mutableStateOf(false) }
    Image(photo, description, Modifier.fillMaxWidth().heightIn(max = 240.dp).clickable { isLarge = true }, contentScale = ContentScale.Fit)
    if (isLarge) {
        Dialog(onDismissRequest = { isLarge = false }, DialogProperties(usePlatformDefaultWidth = false)) {
            Image(photo, description, Modifier.fillMaxSize().clickable { isLarge = false }, contentScale = ContentScale.Fit)
        }
    }
}

/** What to do while the map moves under the pin. */
@Composable
internal fun Moving(onDone: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.details_moving), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onDone) { Text(stringResource(R.string.details_move_done)) }
            TextButton(onClick = onCancel) { Text(stringResource(R.string.swap_cancel)) }
        }
    }
}
