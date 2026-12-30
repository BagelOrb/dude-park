package com.bagelorb.dudepark.feature.account

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.backup.RestoreResult
import com.bagelorb.dudepark.core.export.ExportCounts
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.ui.CustomRangeDialog
import com.bagelorb.dudepark.core.ui.TIME_PRESETS
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Settings › Data & storage: wires the ViewModel and the system pickers and the share sheet to [DataContent]. */
@Composable
fun DataScreen(viewModel: DataViewModel, onOpenBackupSettings: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        viewModel.onOpenExportPicked(it?.toString())
    }
    val restoreLauncher = rememberLauncherForActivityResult(OpenBackupFile()) { picked ->
        viewModel.onBackupFilesPicked(picked.map { it.toString() })
    }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        viewModel.onSaveTargetPicked(it?.toString())
    }

    LaunchedEffect(state.pendingShare) {
        state.pendingShare?.let { file ->
            val chooser = Intent.createChooser(exportShareIntent(context, file), context.getString(R.string.export_share_title))
            context.startActivity(chooser)
            viewModel.onShareHandled()
        }
    }
    LaunchedEffect(state.pendingSave) {
        state.pendingSave?.let { name ->
            saveLauncher.launch(name)
            viewModel.onSavePickerLaunched()
        }
    }

    val actions = DataActions(
        onExport = viewModel::onExportClicked,
        onOpenExport = { openLauncher.launch(EXPORT_MIME_TYPES) },
        onRestore = { restoreLauncher.launch(BACKUP_MIME_TYPES) },
        onReplaceSettings = viewModel::onReplaceSettings,
        onKeepMySettings = viewModel::onKeepMySettings,
        onCloseExport = viewModel::onCloseExportClicked,
        exportDialog = ExportDialogActions(
            onRangeChosen = viewModel::onRangeChosen,
            onShare = viewModel::onShareClicked,
            onSave = viewModel::onSaveClicked,
            onDismiss = viewModel::onExportDismissed,
            onMessageShown = viewModel::onExportMessageShown,
        ),
        onOpenBackupSettings = onOpenBackupSettings,
    )
    DataContent(state, actions, modifier)
}

/** What the Data screen does. */
class DataActions(
    val onExport: () -> Unit,
    val onOpenExport: () -> Unit,
    val onRestore: () -> Unit,
    val onReplaceSettings: () -> Unit,
    val onKeepMySettings: () -> Unit,
    val onCloseExport: () -> Unit,
    val exportDialog: ExportDialogActions,
    val onOpenBackupSettings: () -> Unit,
)

/** What the export dialog does, and the message after it. */
class ExportDialogActions(
    val onRangeChosen: (TimeFilter) -> Unit,
    val onShare: () -> Unit,
    val onSave: () -> Unit,
    val onDismiss: () -> Unit,
    val onMessageShown: () -> Unit,
)

@Composable
fun DataContent(state: DataUiState, actions: DataActions, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val exportMessage = state.exportMessage?.let { stringResource(it.textRes()) }
    LaunchedEffect(state.exportMessage) {
        if (exportMessage != null) {
            snackbar.showSnackbar(exportMessage)
            actions.exportDialog.onMessageShown()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
            state.viewing?.let { name ->
                ListItem(
                    headlineContent = { Text(stringResource(R.string.data_viewing, name)) },
                    trailingContent = { TextButton(onClick = actions.onCloseExport) { Text(stringResource(R.string.data_close_export)) } },
                )
                HorizontalDivider()
            }
            DataEntry(R.string.data_export, R.string.data_export_summary, actions.onExport)
            DataEntry(R.string.data_open_export, R.string.data_open_export_summary, actions.onOpenExport, enabled = !state.opening)
            DataEntry(R.string.data_restore, R.string.data_restore_summary, actions.onRestore, enabled = !state.restoreInProgress)
            DataEntry(R.string.data_backup_settings, R.string.data_backup_settings_summary, actions.onOpenBackupSettings)
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.opening) Text(stringResource(R.string.data_opening))
                state.openFailure?.let { failure ->
                    openFailureText(context, failure)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
                if (state.restoreInProgress) Text(stringResource(R.string.data_restore_in_progress))
                state.restoreResult?.let { RestoreMessage(it) }
                state.restoreFailure?.let { RestoreMessage(it) }
                state.settingsOutcome?.let { Text(stringResource(it.textRes())) }
            }
        }
    }

    state.settingsPrompt?.let { SettingsPromptDialog(it, actions) }

    state.exportDialog?.let { dialog ->
        ExportDialog(dialog.filter, dialog.counts, state.exportBusy, actions.exportDialog)
    }
}

/** After a restore: whether the backup's settings replace the ones in use. */
@Composable
private fun SettingsPromptDialog(prompt: SettingsPrompt, actions: DataActions) {
    val saved = remember(prompt) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault()).format(prompt.savedAt)
    }
    AlertDialog(
        onDismissRequest = actions.onKeepMySettings,
        title = { Text(stringResource(R.string.data_restore_settings_title)) },
        text = { Text(stringResource(R.string.data_restore_settings_ask, saved)) },
        confirmButton = {
            TextButton(onClick = actions.onReplaceSettings) { Text(stringResource(R.string.data_restore_settings_replace)) }
        },
        dismissButton = {
            TextButton(onClick = actions.onKeepMySettings) { Text(stringResource(R.string.data_restore_settings_keep)) }
        },
    )
}

@Composable
private fun DataEntry(title: Int, summary: Int, onClick: () -> Unit, enabled: Boolean = true) {
    ListItem(
        headlineContent = { Text(stringResource(title)) },
        supportingContent = { Text(stringResource(summary)) },
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick),
    )
    HorizontalDivider()
}

/** The export dialog: the range (the same choices as the map's time filter), what the file will hold, the warning, then Share or Save. */
@Composable
private fun ExportDialog(
    filter: TimeFilter,
    counts: ExportCounts?,
    busy: Boolean,
    actions: ExportDialogActions,
) {
    var customOpen by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) actions.onDismiss() },
        title = { Text(stringResource(R.string.export_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.export_dialog_range), style = MaterialTheme.typography.titleSmall)
                RangeChips(filter, onChosen = actions.onRangeChosen, onCustom = { customOpen = true })
                Text(
                    if (counts == null) {
                        stringResource(R.string.export_dialog_counting)
                    } else {
                        stringResource(R.string.export_dialog_counts, counts.locs, counts.estimates)
                    },
                )
                Text(stringResource(R.string.export_dialog_warning), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = actions.onDismiss, enabled = !busy) { Text(stringResource(R.string.export_cancel)) }
                TextButton(onClick = actions.onSave, enabled = !busy) { Text(stringResource(R.string.export_save)) }
                TextButton(onClick = actions.onShare, enabled = !busy) { Text(stringResource(R.string.export_share)) }
            }
        },
    )
    if (customOpen) {
        CustomRangeDialog(
            initial = filter as? TimeFilter.Custom,
            today = LocalDate.now(),
            onConfirm = {
                customOpen = false
                actions.onRangeChosen(it)
            },
            onDismiss = { customOpen = false },
        )
    }
}

/** The presets of the time filter and *Custom*, which shows its two days once chosen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RangeChips(filter: TimeFilter, onChosen: (TimeFilter) -> Unit, onCustom: () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TIME_PRESETS.forEach { (preset, label) ->
            FilterChip(selected = filter == preset, onClick = { onChosen(preset) }, label = { Text(stringResource(label)) })
        }
        FilterChip(
            selected = filter is TimeFilter.Custom,
            onClick = onCustom,
            label = {
                Text(
                    if (filter is TimeFilter.Custom) {
                        "${filter.first} – ${filter.last}"
                    } else {
                        stringResource(R.string.map_time_custom)
                    },
                )
            },
        )
    }
}

private fun ExportMessage.textRes() = when (this) {
    ExportMessage.Saved -> R.string.export_saved
    ExportMessage.SaveFailed -> R.string.export_save_failed
    ExportMessage.Failed -> R.string.export_failed
}

private fun SettingsRestoreOutcome.textRes(): Int = when (this) {
    SettingsRestoreOutcome.Applied -> R.string.data_restore_settings_applied
    SettingsRestoreOutcome.Kept -> R.string.data_restore_settings_kept
    SettingsRestoreOutcome.NoneInBackup -> R.string.data_restore_settings_none
    SettingsRestoreOutcome.Unreadable -> R.string.data_restore_settings_unreadable
}

@Composable
private fun RestoreMessage(result: RestoreResult) {
    when (result) {
        is RestoreResult.Restored -> Text(restoreSummary(LocalContext.current.resources, result))
        is RestoreResult.TooNew ->
            Text(
                stringResource(R.string.data_restore_too_new, result.fileVersion, result.appVersion),
                color = MaterialTheme.colorScheme.error,
            )
        RestoreResult.Failed -> Text(stringResource(R.string.data_restore_failed), color = MaterialTheme.colorScheme.error)
        RestoreResult.Unreadable -> Text(stringResource(R.string.data_restore_unreadable), color = MaterialTheme.colorScheme.error)
    }
}

/** What a finished restore says: what was added, and how much the phone already had. */
internal fun restoreSummary(resources: Resources, result: RestoreResult.Restored): String {
    val spotsSkipped = result.marksSkipped + result.pinsSkipped
    if (!result.holdsLog) return resources.getString(R.string.data_restore_done_small, result.marksAdded + result.pinsAdded, spotsSkipped)
    return resources.getString(
        R.string.data_restore_done, result.locsAdded, result.estimatesAdded, result.marksAdded, result.pinsAdded,
        result.locsSkipped + result.estimatesSkipped + spotsSkipped,
    )
}

/** What a data export may be delivered as: `.json` files often arrive as one of the last two (see the intent filters). */
private val EXPORT_MIME_TYPES = arrayOf("application/json", "application/octet-stream", "text/plain")

internal val BACKUP_MIME_TYPES = arrayOf("application/octet-stream", "*/*")

/** The system file picker, opened in `Documents/DudePark/` where the backups are; for several files, as there are small and full ones. */
internal class OpenBackupFile : ActivityResultContracts.OpenMultipleDocuments() {
    @SuppressLint("InlinedApi") // EXTRA_INITIAL_URI is only a string; versions before Android 8 ignore the extra
    override fun createIntent(context: Context, input: Array<String>): Intent {
        val intent = super.createIntent(context, input)
        // The document id of the folder on the primary storage; the picker falls back to its default if it can't use it.
        intent.putExtra(
            DocumentsContract.EXTRA_INITIAL_URI,
            "content://com.android.externalstorage.documents/document/primary%3ADocuments%2FDudePark".toUri(),
        )
        return intent
    }
}
