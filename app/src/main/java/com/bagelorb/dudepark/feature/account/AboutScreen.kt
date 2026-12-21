package com.bagelorb.dudepark.feature.account

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.backup.RestoreResult
import java.time.ZoneId

/** The About tab: wires the ViewModel and the system file picker to [AboutContent]. */
@Composable
fun AboutScreen(viewModel: AboutViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val restoreLauncher = rememberLauncherForActivityResult(OpenBackupFile()) { viewModel.onBackupFilePicked(it?.toString()) }

    LifecycleResumeEffect(Unit) {
        viewModel.onResumed()
        onPauseOrDispose { }
    }

    AboutContent(state, onRestore = { restoreLauncher.launch(BACKUP_MIME_TYPES) }, modifier = modifier)
}

@Composable
fun AboutContent(state: AboutUiState, onRestore: () -> Unit, modifier: Modifier = Modifier) {
    val texts = AboutTexts(
        missing = stringResource(R.string.about_value_missing),
        never = stringResource(R.string.about_value_never),
        available = stringResource(R.string.about_value_available),
        noPlayServices = stringResource(R.string.about_value_no_play_services),
        notGranted = stringResource(R.string.about_value_not_granted),
        precise = stringResource(R.string.about_value_precise),
        approximate = stringResource(R.string.about_value_approximate),
        denied = stringResource(R.string.about_value_denied),
        granted = stringResource(R.string.about_value_granted),
    )
    val groups = AboutRows.build(state.data, texts, ZoneId.systemDefault())
    val context = LocalContext.current
    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.account_menu_about), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = {
                    val text = AboutRows.toPlainText(groups) { context.getString(it) }
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("About", text))
                }) { Text(stringResource(R.string.about_copy_all)) }
            }
        },
    ) { padding ->
        SelectionContainer {
            Column(Modifier.padding(padding).padding(horizontal = 16.dp).verticalScroll(rememberScrollState())) {
                groups.forEach { group ->
                    Text(
                        stringResource(group.title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                    )
                    group.rows.forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(stringResource(row.label), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(row.value, Modifier.weight(1f), textAlign = TextAlign.End)
                        }
                    }
                }
                // T14 moves this to Account › Data and removes it here.
                Column(Modifier.padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onRestore, enabled = !state.restoreInProgress) { Text(stringResource(R.string.about_restore)) }
                    if (state.restoreInProgress) Text(stringResource(R.string.about_restore_in_progress))
                    state.restoreResult?.let { RestoreMessage(it) }
                }
            }
        }
    }
}

@Composable
private fun RestoreMessage(result: RestoreResult) {
    when (result) {
        is RestoreResult.Restored -> Text(
            stringResource(
                R.string.about_restore_done, result.fixesAdded, result.estimatesAdded, result.fixesSkipped + result.estimatesSkipped,
            ),
        )
        is RestoreResult.TooNew ->
            Text(stringResource(R.string.about_restore_too_new, result.fileVersion, result.appVersion), color = MaterialTheme.colorScheme.error)
        RestoreResult.Failed -> Text(stringResource(R.string.about_restore_failed), color = MaterialTheme.colorScheme.error)
        RestoreResult.Unreadable -> Text(stringResource(R.string.about_restore_unreadable), color = MaterialTheme.colorScheme.error)
    }
}

private val BACKUP_MIME_TYPES = arrayOf("application/octet-stream", "*/*")

/** The system file picker, opened in `Documents/DudePark/` where the backup copies are. */
private class OpenBackupFile : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent {
        val intent = super.createIntent(context, input)
        // The document id of the folder on the primary storage; the picker falls back to its default if it can't use it.
        intent.putExtra(
            DocumentsContract.EXTRA_INITIAL_URI,
            Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADocuments%2FDudePark"),
        )
        return intent
    }
}
