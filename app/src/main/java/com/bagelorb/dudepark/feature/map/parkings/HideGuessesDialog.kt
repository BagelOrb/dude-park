package com.bagelorb.dudepark.feature.map.parkings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R

/** Asks whether guesses can go. Closing it keeps them, and doesn't count as an answer to whether to ask again. */
@Composable
internal fun HideGuessesDialog(onAnswer: (hides: Boolean, asksAgain: Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = { onAnswer(false, true) },
        confirmButton = {},
        title = { Text(stringResource(R.string.hide_guesses_title)) },
        text = { HideGuessesQuestion(onAnswer) },
    )
}

@Composable
internal fun HideGuessesQuestion(onAnswer: (hides: Boolean, asksAgain: Boolean) -> Unit) {
    var isLast by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.hide_guesses_explained))
        Row(
            Modifier.fillMaxWidth().toggleable(isLast, role = Role.Checkbox) { isLast = it },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = isLast, onCheckedChange = null)
            Text(stringResource(R.string.hide_guesses_never))
        }
        Column(Modifier.align(Alignment.End), horizontalAlignment = Alignment.End) {
            TextButton(onClick = { onAnswer(true, !isLast) }) { Text(stringResource(R.string.hide_guesses_yes)) }
            TextButton(onClick = { onAnswer(false, !isLast) }) { Text(stringResource(R.string.hide_guesses_no)) }
        }
    }
}
