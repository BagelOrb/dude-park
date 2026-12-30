package com.bagelorb.dudepark.feature.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.core.backup.DatabaseRestore
import com.bagelorb.dudepark.core.backup.RestoreResult
import com.bagelorb.dudepark.core.datasource.DataSource
import com.bagelorb.dudepark.core.datasource.DataView
import com.bagelorb.dudepark.core.datasource.OpenResult
import com.bagelorb.dudepark.core.export.DataExporter
import com.bagelorb.dudepark.core.export.ExportCounts
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.SettingsRepository
import com.bagelorb.dudepark.core.settings.SettingsSnapshot
import com.bagelorb.dudepark.core.settings.timeFilterOf
import java.io.File
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The export dialog: the range chosen and, once counted, what the file will hold. */
data class ExportDialog(val filter: TimeFilter, val counts: ExportCounts? = null)

/** The result of the last export, shown once. */
enum class ExportMessage { Saved, SaveFailed, Failed }

/** What became of the settings a restored backup carried. */
enum class SettingsRestoreOutcome {
    /** The backup's settings were applied. */
    Applied,

    /** The user chose *Keep mine*. */
    Kept,

    /** The backup holds no settings (it is from before settings were carried). */
    NoneInBackup,

    /** The backup's settings could not be read; the settings were left alone. */
    Unreadable,
}

/** The readable settings of a restored backup, and when the backup saved them. */
data class SettingsPrompt(val settings: Settings, val savedAt: Instant)

data class DataUiState(
    /** Whether this Android version keeps a backup copy in `Documents/DudePark/` (Android 11+). */
    val backupAvailable: Boolean = true,
    /** A backup file is being merged into the database. */
    val restoreInProgress: Boolean = false,
    /** What the last restore added, all files together; null if none was restored since the app started. */
    val restoreResult: RestoreResult.Restored? = null,
    /** Why a file of the last restore wasn't restored (never [RestoreResult.Restored]); there can be a [restoreResult] beside it. */
    val restoreFailure: RestoreResult? = null,
    /** What became of the settings of the last restored backup; null while the user still has to choose, or if none was restored. */
    val settingsOutcome: SettingsRestoreOutcome? = null,
    /** The backup's settings, waiting for the user's choice between *Replace* and *Keep mine*. */
    val settingsPrompt: SettingsPrompt? = null,
    val exportDialog: ExportDialog? = null,
    /** An export is being written. */
    val exportBusy: Boolean = false,
    val exportMessage: ExportMessage? = null,
    /** An export file is being opened. */
    val opening: Boolean = false,
    /** Why the last file wasn't opened (never [OpenResult.Opened]); null if it was, or none was tried. */
    val openFailure: OpenResult? = null,
    /** The file name of the export being viewed, or null while my own data is shown. */
    val viewing: String? = null,
    /** A file the screen should hand to the share sheet, then report with [DataViewModel.onShareHandled]. */
    val pendingShare: File? = null,
    /** A file name the screen should offer in the save picker, then report with [DataViewModel.onSavePickerLaunched]. */
    val pendingSave: String? = null,
)

/**
 * State and events of Account › Data: *Export…* (range dialog, then share or save), *Open export…*, and *Restore from backup*
 * (moved here from About). Opening and closing the export itself is [DataSource]'s business; the screens read the result there.
 */
class DataViewModel(
    private val restore: DatabaseRestore,
    private val backupAvailable: Boolean,
    private val dataSource: DataSource,
    private val exporter: DataExporter,
    private val settings: SettingsRepository,
    private val log: (message: String, error: Throwable) -> Unit,
) : ViewModel() {
    private val local = MutableStateFlow(DataUiState(backupAvailable = backupAvailable))
    private var counting: Job? = null

    /** The settings of the backup that were applied last; null while none were. */
    private var fromBackup: SettingsPrompt? = null

    val uiState: StateFlow<DataUiState> = combine(local, dataSource.view) { local, view ->
        local.copy(viewing = (view as? DataView.Imported)?.info?.fileName)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, local.value)

    // --- Export ---

    /** *Export…*: opens the dialog with the range the map shows. */
    fun onExportClicked() {
        val filter = timeFilterOf(settings.settings.value)
        local.update { it.copy(exportDialog = ExportDialog(filter), exportMessage = null) }
        count(filter)
    }

    fun onRangeChosen(filter: TimeFilter) {
        local.update { it.copy(exportDialog = ExportDialog(filter)) }
        count(filter)
    }

    fun onExportDismissed() {
        counting?.cancel()
        local.update { it.copy(exportDialog = null) }
    }

    /** *Share*: writes the file to the cache and gives it to the screen for the share sheet. */
    @Suppress("TooGenericExceptionCaught") // export boundary: the file system and the database may throw anything; logged and shown
    fun onShareClicked() {
        val filter = local.value.exportDialog?.filter ?: return
        if (local.value.exportBusy) return
        local.update { it.copy(exportBusy = true) }
        viewModelScope.launch {
            try {
                val file = exporter.writeToCache(filter)
                local.update { it.copy(exportBusy = false, exportDialog = null, pendingShare = file) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("Writing the export to share failed", e)
                local.update { it.copy(exportBusy = false, exportDialog = null, exportMessage = ExportMessage.Failed) }
            }
        }
    }

    fun onShareHandled() = local.update { it.copy(pendingShare = null) }

    /** *Save…*: asks the screen for the save picker, with the file name to offer. */
    fun onSaveClicked() {
        val filter = local.value.exportDialog?.filter ?: return
        viewModelScope.launch { local.update { it.copy(pendingSave = exporter.fileName(filter)) } }
    }

    fun onSavePickerLaunched() = local.update { it.copy(pendingSave = null) }

    /** The save picker returned (null: cancelled, and the dialog stays). Writes the export to the chosen document. */
    fun onSaveTargetPicked(uri: String?) {
        val filter = local.value.exportDialog?.filter ?: return
        if (uri == null || local.value.exportBusy) return
        local.update { it.copy(exportBusy = true) }
        viewModelScope.launch {
            val saved = exporter.writeToDocument(filter, uri)
            local.update {
                val message = if (saved) ExportMessage.Saved else ExportMessage.SaveFailed
                it.copy(exportBusy = false, exportDialog = null, exportMessage = message)
            }
        }
    }

    fun onExportMessageShown() = local.update { it.copy(exportMessage = null) }

    private fun count(filter: TimeFilter) {
        counting?.cancel()
        counting = viewModelScope.launch {
            val counts = exporter.counts(filter)
            local.update { state ->
                if (state.exportDialog?.filter == filter) state.copy(exportDialog = ExportDialog(filter, counts)) else state
            }
        }
    }

    // --- Open export ---

    /** The file picker of *Open export…* returned (null: cancelled). */
    fun onOpenExportPicked(uri: String?) {
        if (uri == null || local.value.opening) return
        local.update { it.copy(opening = true, openFailure = null) }
        viewModelScope.launch {
            val result = dataSource.open(uri)
            local.update { it.copy(opening = false, openFailure = result.takeIf { r -> r != OpenResult.Opened }) }
        }
    }

    /** *Close export*: back to my own data. */
    fun onCloseExportClicked() {
        viewModelScope.launch { dataSource.close() }
    }

    // --- Restore from backup ---

    /** The system file picker returned (empty: cancelled). Merges the chosen backup files into the database. */
    fun onBackupFilesPicked(uris: List<String>) {
        if (uris.isEmpty() || local.value.restoreInProgress) return
        local.update {
            it.copy(restoreInProgress = true, restoreResult = null, restoreFailure = null, settingsOutcome = null, settingsPrompt = null)
        }
        viewModelScope.launch {
            val results = uris.map { restore.restore(it) }
            val restored = results.filterIsInstance<RestoreResult.Restored>().reduceOrNull(RestoreResult.Restored::plus)
            val failure = results.firstOrNull { it !is RestoreResult.Restored }
            local.update { it.copy(restoreInProgress = false, restoreResult = restored, restoreFailure = failure) }
            if (restored != null) carrySettingsOver(restored.settings)
        }
    }

    /**
     * A fresh install takes the backup's settings; changed settings ask first, unless the backup has the same; a missing or unreadable
     * snapshot leaves them alone. Settings that only came from another backup give way to later saved ones without asking.
     */
    private fun carrySettingsOver(snapshot: SettingsSnapshot?) {
        if (snapshot == null) {
            local.update { it.copy(settingsOutcome = SettingsRestoreOutcome.NoneInBackup) }
            return
        }
        val loaded = settings.readText(snapshot.text)
        val earlier = fromBackup?.takeIf { settings.isSameOutsideMap(it.settings) }
        when {
            loaded == null -> local.update { it.copy(settingsOutcome = SettingsRestoreOutcome.Unreadable) }
            (settings.isSameOutsideMap(loaded) && settings.hasOverridesOutsideMap()) || earlier?.isSavedAfter(snapshot) == true ->
                local.update { it.copy(settingsOutcome = SettingsRestoreOutcome.Kept) }
            earlier != null || !settings.hasOverridesOutsideMap() -> applySettings(SettingsPrompt(loaded, snapshot.savedAt))
            else -> local.update { it.copy(settingsPrompt = SettingsPrompt(loaded, snapshot.savedAt)) }
        }
    }

    private fun SettingsPrompt.isSavedAfter(other: SettingsSnapshot) = savedAt >= other.savedAt

    /** *Replace* in the dialog: the backup's settings replace the user's. */
    fun onReplaceSettings() {
        val prompt = local.value.settingsPrompt ?: return
        local.update { it.copy(settingsPrompt = null) }
        applySettings(prompt)
    }

    /** *Keep mine* in the dialog: nothing changes. */
    fun onKeepMySettings() = local.update { it.copy(settingsPrompt = null, settingsOutcome = SettingsRestoreOutcome.Kept) }

    private fun applySettings(loaded: SettingsPrompt) {
        settings.replaceAll(loaded.settings)
        fromBackup = loaded
        local.update { it.copy(settingsOutcome = SettingsRestoreOutcome.Applied) }
    }
}
