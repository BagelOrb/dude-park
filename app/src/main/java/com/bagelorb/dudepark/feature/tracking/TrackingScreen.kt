package com.bagelorb.dudepark.feature.tracking

import android.Manifest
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.backup.RestoreResult
import com.bagelorb.dudepark.core.ui.mostLikelyText
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** The home screen: wires the ViewModel and the system permission dialog to [TrackingContent]. */
@Composable
fun TrackingScreen(
    viewModel: TrackingViewModel,
    onOpenGpsCheck: () -> Unit,
    onOpenMap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { viewModel.onPermissionResult() }

    val restoreLauncher = rememberLauncherForActivityResult(OpenBackupFile()) { viewModel.onBackupFilePicked(it?.toString()) }

    LifecycleResumeEffect(Unit) {
        viewModel.onResumed()
        onPauseOrDispose { }
    }

    LaunchedEffect(state.permissionPromptPending) {
        if (state.permissionPromptPending) {
            viewModel.onPermissionPromptShown()
            val permissions = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) permissions += Manifest.permission.POST_NOTIFICATIONS
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) permissions += Manifest.permission.ACTIVITY_RECOGNITION
            permissionLauncher.launch(permissions.toTypedArray())
        }
    }

    TrackingContent(
        state,
        onStart = viewModel::onStartClicked,
        onStop = viewModel::onStopClicked,
        onOpenGpsCheck = onOpenGpsCheck,
        onOpenMap = onOpenMap,
        onRestore = { restoreLauncher.launch(BACKUP_MIME_TYPES) },
        modifier = modifier,
    )
}

@Composable
fun TrackingContent(
    state: TrackingUiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onOpenGpsCheck: () -> Unit,
    onOpenMap: () -> Unit,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.safeDrawingPadding().padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(if (state.isTracking) R.string.home_status_on else R.string.home_status_off),
                style = MaterialTheme.typography.titleMedium,
            )
            state.problem?.let {
                Text(stringResource(problemText(it)), color = MaterialTheme.colorScheme.error)
            }
            state.failure?.let {
                Text(stringResource(failureText(it)), color = MaterialTheme.colorScheme.error)
            }
            if (state.isTracking) {
                Button(onClick = onStop) { Text(stringResource(R.string.home_stop)) }
            } else {
                Button(onClick = onStart) { Text(stringResource(R.string.home_start)) }
            }
            Text(stringResource(R.string.home_stored_count, state.storedFixCount), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.home_latest_title), style = MaterialTheme.typography.titleSmall)
            val fix = state.latestFix
            if (fix == null) {
                Text(stringResource(R.string.home_latest_none))
            } else {
                Text(stringResource(R.string.home_latest_time, TIME_FORMAT.format(fix.time)))
                Text(stringResource(R.string.gps_latitude, coordinate(fix.latitude)), style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.gps_longitude, coordinate(fix.longitude)), style = MaterialTheme.typography.headlineSmall)
                val accuracy = fix.accuracyMeters
                    ?.let { stringResource(R.string.gps_accuracy, it) }
                    ?: stringResource(R.string.gps_accuracy_unknown)
                Text(stringResource(R.string.home_latest_accuracy, accuracy))
            }
            Text(stringResource(R.string.home_activity_title), style = MaterialTheme.typography.titleSmall)
            val estimateText = state.latestActivity?.mostLikelyText()
            Text(
                when {
                    estimateText != null -> estimateText
                    !state.activityPermissionGranted -> stringResource(R.string.home_activity_no_permission)
                    else -> stringResource(R.string.home_activity_none)
                },
            )
            Button(onClick = onOpenMap) { Text(stringResource(R.string.home_open_map)) }
            OutlinedButton(onClick = onOpenGpsCheck) { Text(stringResource(R.string.home_open_gps_check)) }
            OutlinedButton(onClick = onRestore, enabled = !state.restoreInProgress) { Text(stringResource(R.string.home_restore)) }
            if (state.restoreInProgress) Text(stringResource(R.string.home_restore_in_progress))
            state.restoreResult?.let { RestoreMessage(it) }
            state.version?.let {
                Text(
                    stringResource(R.string.home_version_footer, it.name, it.databaseVersion),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun RestoreMessage(result: RestoreResult) {
    when (result) {
        is RestoreResult.Restored -> Text(
            stringResource(
                R.string.home_restore_done, result.fixesAdded, result.estimatesAdded, result.fixesSkipped + result.estimatesSkipped,
            ),
        )
        is RestoreResult.TooNew ->
            Text(stringResource(R.string.home_restore_too_new, result.fileVersion, result.appVersion), color = MaterialTheme.colorScheme.error)
        RestoreResult.Failed -> Text(stringResource(R.string.home_restore_failed), color = MaterialTheme.colorScheme.error)
        RestoreResult.Unreadable -> Text(stringResource(R.string.home_restore_unreadable), color = MaterialTheme.colorScheme.error)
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

private val TIME_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault())

private fun coordinate(value: Double) = String.format(Locale.US, "%.6f", value)

@StringRes
private fun problemText(problem: TrackingProblem): Int = when (problem) {
    TrackingProblem.PermissionDenied -> R.string.home_problem_permission_denied
    TrackingProblem.ApproximateOnly -> R.string.home_problem_approximate_only
    TrackingProblem.LocationOff -> R.string.home_problem_location_off
}

@StringRes
private fun failureText(failure: TrackingFailure): Int = when (failure) {
    TrackingFailure.PermissionRevoked -> R.string.home_failure_permission_revoked
    TrackingFailure.LocationUnavailable -> R.string.home_failure_location_unavailable
}
