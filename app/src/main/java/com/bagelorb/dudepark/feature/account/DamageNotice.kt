package com.bagelorb.dudepark.feature.account

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.backup.BackupCopy
import com.bagelorb.dudepark.core.backup.BackupKind
import com.bagelorb.dudepark.core.backup.RestoreResult
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** What one can do about damaged data. [onRestore] is null where the app makes no backup copies. */
class DamageActions(val onRestore: (() -> Unit)?, val onDismiss: () -> Unit)

/** The [DamageActions] of [viewModel] in [state], with the system's file picker for when no copy is known. */
@Composable
fun damageActionsOf(viewModel: DamageViewModel, state: DamageUiState?, backupAvailable: Boolean): DamageActions {
    val picker = rememberLauncherForActivityResult(OpenBackupFile()) { picked -> viewModel.onFilesPicked(picked.map { it.toString() }) }
    val onRestore = { if (state?.asksForFile == true) picker.launch(BACKUP_MIME_TYPES) else viewModel.onRestoreClicked() }
    return DamageActions(onRestore.takeIf { backupAvailable }, viewModel::onDismiss)
}

/** Says in [snackbar] that the backup is back, or that the notice was dismissed, with *Undo*. */
@Composable
fun DamageSnackbar(viewModel: DamageViewModel, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    LaunchedEffect(viewModel, snackbar) {
        viewModel.messages.collect { message ->
            when (message) {
                is DamageMessage.Restored -> {
                    val text = message.copy?.let { context.getString(R.string.damage_restored_copy, timeOf(it)) }
                    snackbar.showSnackbar(text ?: context.getString(R.string.damage_restored))
                }
                is DamageMessage.Dismissed -> {
                    val undo = context.getString(R.string.map_edit_undo)
                    val result = snackbar.showSnackbar(context.getString(R.string.damage_dismissed), undo, duration = SnackbarDuration.Long)
                    if (result == SnackbarResult.ActionPerformed) viewModel.onUndoDismiss(message.damage)
                }
            }
        }
    }
}

/** [DamageNotice] above the map, for when Home has something else to say in its sheet. */
@Composable
fun DamageBanner(state: DamageUiState, actions: DamageActions, modifier: Modifier = Modifier) {
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        DamageNotice(state, actions, Modifier.padding(start = 16.dp), isMain = false)
    }
}

/**
 * Says why the app is empty, or what is back of it, and offers the backup, until that is restored or this is dismissed. It
 * [is the main thing][isMain] or not.
 */
@Composable
fun DamageNotice(state: DamageUiState, actions: DamageActions, modifier: Modifier = Modifier, isMain: Boolean = true) {
    Row(modifier) {
        Column(Modifier.weight(1f).padding(top = 12.dp)) {
            val style = if (isMain) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge
            val back = state.restored
            val title = back?.let { stringResource(R.string.damage_restored_copy, timeOf(it)) } ?: stringResource(R.string.damage_text)
            Text(title, style = style)
            Text(copyText(state))
            locsText(state)?.let { Text(it) }
            if (actions.onRestore != null) {
                val label = when {
                    state.isRestoring -> R.string.data_restore_in_progress
                    state.asksForFile -> R.string.damage_choose_file
                    else -> R.string.data_restore
                }
                RestoreButton(actions.onRestore, isEnabled = !state.isRestoring, isMain) { Text(stringResource(label)) }
            }
        }
        IconButton(onClick = actions.onDismiss, enabled = !state.isRestoring) {
            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.damage_dismiss))
        }
    }
}

@Composable
private fun RestoreButton(onClick: () -> Unit, isEnabled: Boolean, isMain: Boolean, label: @Composable () -> Unit) {
    if (isMain) {
        Button(onClick, Modifier.padding(top = 8.dp), isEnabled) { label() }
    } else {
        TextButton(onClick, enabled = isEnabled) { label() }
    }
}

/** Which copy there is, or why it can't be used. */
@Composable
private fun copyText(state: DamageUiState): String {
    val copy = state.damage.lastCopy
    return when (val failure = state.failure) {
        is RestoreResult.TooNew -> stringResource(R.string.data_restore_too_new, failure.fileVersion, failure.appVersion)
        RestoreResult.Unreadable ->
            if (copy == null || state.hasPickedFile) {
                stringResource(R.string.data_restore_unreadable)
            } else {
                stringResource(R.string.damage_copy_unreadable, timeOf(copy))
            }
        RestoreResult.Failed -> stringResource(R.string.data_restore_failed)
        is RestoreResult.Restored, null ->
            if (copy == null) stringResource(R.string.damage_no_copy) else stringResource(R.string.damage_copy, timeOf(copy))
    }
}

/** Up to when the locs come back, where that isn't the time of the last copy, as that is a small one. */
@Composable
private fun locsText(state: DamageUiState): String? {
    if (state.failure != null || state.damage.lastCopy?.kind != BackupKind.SMALL) return null
    val full = state.damage.copies.firstOrNull { it.kind == BackupKind.FULL } ?: return stringResource(R.string.damage_copy_no_locs)
    return stringResource(R.string.damage_copy_locs, timeOf(full))
}

private fun timeOf(copy: BackupCopy): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withZone(ZoneId.systemDefault()).format(copy.madeAt)
