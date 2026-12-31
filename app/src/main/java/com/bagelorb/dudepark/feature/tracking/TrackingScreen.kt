package com.bagelorb.dudepark.feature.tracking

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.ui.mostLikelyText
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Settings › Tracking: wires the ViewModel and the system permission dialog to [TrackingContent]. */
@Composable
fun TrackingScreen(viewModel: TrackingViewModel, onOpenSettings: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    TrackingPermissions(viewModel, state)
    TrackingContent(
        state,
        onStart = viewModel::onStartClicked,
        onStop = viewModel::onStopClicked,
        onOpenAppSettings = context::openAppSettings,
        onOpenSettings = onOpenSettings,
        modifier = modifier,
    )
}

/** Asks for the permissions when the ViewModel wants them, and tells it when the user comes back from the system settings. */
@Composable
internal fun TrackingPermissions(viewModel: TrackingViewModel, state: TrackingUiState) {
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { viewModel.onPermissionResult() }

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
}

@Composable
fun TrackingContent(
    state: TrackingUiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.statusBarsPadding().padding(24.dp).verticalScroll(rememberScrollState()),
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
            state.blindness?.takeIf { state.problem != TrackingProblem.LocationOff }?.let {
                Text(stringResource(blindnessText(it)), color = MaterialTheme.colorScheme.error)
            }
            if (state.isTracking) {
                Button(onClick = onStop) { Text(stringResource(R.string.home_stop)) }
            } else {
                Button(onClick = onStart) { Text(stringResource(R.string.home_start)) }
            }
            TrackingHints(state, onOpenAppSettings)
            Text(stringResource(R.string.home_stored_count, state.storedLocCount), style = MaterialTheme.typography.bodyLarge)
            val loc = state.latestLoc
            if (loc == null) {
                Text(stringResource(R.string.home_latest_none))
            } else {
                val accuracy = loc.accuracyMeters
                    ?.let { stringResource(R.string.gps_accuracy, it) }
                    ?: stringResource(R.string.gps_accuracy_unknown)
                Text(stringResource(R.string.home_latest, TIME_FORMAT.format(loc.time), accuracy))
            }
            val estimateText = state.latestActivity?.mostLikelyText()
            if (estimateText != null) {
                Text(estimateText)
            } else if (!state.activityPermissionGranted) {
                Text(stringResource(R.string.home_activity_no_permission))
            }
            OutlinedButton(onClick = onOpenSettings) { Text(stringResource(R.string.tracking_open_settings)) }
        }
    }
}

/** What the user could still allow, with a button to where that is done. Android 11+ allows background location only there. */
@Composable
private fun TrackingHints(state: TrackingUiState, onOpenAppSettings: () -> Unit) {
    if (state.hints.isEmpty() && state.blindness != Blindness.NoBackgroundAccess) return
    state.hints.forEach { Text(stringResource(hintText(it))) }
    OutlinedButton(onClick = onOpenAppSettings) { Text(stringResource(R.string.home_open_app_settings)) }
}

private fun Context.openAppSettings() = startActivity(appSettingsIntent(this))

internal fun appSettingsIntent(context: Context) =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

private val TIME_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault())

@StringRes
internal fun problemText(problem: TrackingProblem): Int = when (problem) {
    TrackingProblem.PermissionDenied -> R.string.home_problem_permission_denied
    TrackingProblem.ApproximateOnly -> R.string.home_problem_approximate_only
    TrackingProblem.LocationOff -> R.string.home_problem_location_off
}

@StringRes
internal fun failureText(failure: TrackingFailure): Int = when (failure) {
    TrackingFailure.PermissionRevoked -> R.string.home_failure_permission_revoked
    TrackingFailure.LocationUnavailable -> R.string.home_failure_location_unavailable
    TrackingFailure.StorageFailed -> R.string.home_failure_storage_failed
    TrackingFailure.StartRefused -> R.string.home_failure_start_refused
    TrackingFailure.NotResumed -> R.string.home_failure_not_resumed
}

@StringRes
internal fun blindnessText(blindness: Blindness): Int = when (blindness) {
    Blindness.LocationOff -> R.string.home_problem_location_off
    Blindness.NoBackgroundAccess -> R.string.tracking_blind_no_background
    Blindness.NoLocs -> R.string.tracking_blind_no_locs
}

@StringRes
private fun hintText(hint: TrackingHint): Int = when (hint) {
    TrackingHint.BackgroundRestricted -> R.string.home_hint_background_restricted
    TrackingHint.MayNotResume -> R.string.home_hint_may_not_resume
    TrackingHint.NotificationHidden -> R.string.home_hint_notification_hidden
}
