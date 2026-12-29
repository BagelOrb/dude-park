package com.bagelorb.dudepark.feature.map.parkings

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.bagelorb.dudepark.R

/** The button that removes the vehicle with this [name], after asking: that can't be undone. */
@Composable
internal fun RemoveVehicle(name: String, onRemove: () -> Unit) {
    var isAsking by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { isAsking = true }) { Text(stringResource(R.string.remove_vehicle)) }
    if (!isAsking) return
    AlertDialog(
        onDismissRequest = { isAsking = false },
        title = { Text(stringResource(R.string.remove_vehicle_title, name)) },
        text = { Text(stringResource(R.string.remove_vehicle_explained)) },
        confirmButton = {
            TextButton(
                onClick = {
                    isAsking = false
                    onRemove()
                },
            ) { Text(stringResource(R.string.remove_vehicle_yes)) }
        },
        dismissButton = { TextButton(onClick = { isAsking = false }) { Text(stringResource(R.string.settings_cancel)) } },
    )
}
