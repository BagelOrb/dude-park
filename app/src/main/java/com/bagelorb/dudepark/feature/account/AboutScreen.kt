package com.bagelorb.dudepark.feature.account

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.backup.RestoreResult
import com.bagelorb.dudepark.core.location.LocationAccess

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
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.statusBarsPadding().padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.about_description), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.about_version, state.version.name, state.version.commit, state.version.databaseVersion),
                style = MaterialTheme.typography.bodyMedium,
            )

            Section(R.string.about_uses_title)
            PermissionRow(R.string.about_permission_location, locationText(state.permissions.location), state.permissions.location == LocationAccess.Precise)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                PermissionRow(R.string.about_permission_notifications, grantedText(state.permissions.notifications), state.permissions.notifications)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                PermissionRow(R.string.about_permission_activity, grantedText(state.permissions.activityRecognition), state.permissions.activityRecognition)
            }
            Text(stringResource(R.string.about_service_fused), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.about_service_activity), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.about_service_tiles), style = MaterialTheme.typography.bodyMedium)

            Section(R.string.about_data_title)
            Text(stringResource(R.string.about_data_counts, state.fixCount, state.estimateCount))
            Text(stringResource(if (state.backupAvailable) R.string.about_backup_location else R.string.about_backup_unavailable))
            OutlinedButton(onClick = onRestore, enabled = !state.restoreInProgress) { Text(stringResource(R.string.about_restore)) }
            if (state.restoreInProgress) Text(stringResource(R.string.about_restore_in_progress))
            state.restoreResult?.let { RestoreMessage(it) }
        }
    }
}

@Composable
private fun Section(@StringRes title: Int) {
    Text(stringResource(title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
}

@Composable
private fun PermissionRow(@StringRes name: Int, state: String, ok: Boolean) {
    Text(
        stringResource(R.string.about_permission_row, stringResource(name), state),
        color = if (ok) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.error,
    )
}

@Composable
private fun locationText(access: LocationAccess) = stringResource(
    when (access) {
        LocationAccess.Precise -> R.string.about_permission_granted
        LocationAccess.ApproximateOnly -> R.string.about_permission_approximate_only
        LocationAccess.None -> R.string.about_permission_denied
    },
)

@Composable
private fun grantedText(granted: Boolean) =
    stringResource(if (granted) R.string.about_permission_granted else R.string.about_permission_denied)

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
