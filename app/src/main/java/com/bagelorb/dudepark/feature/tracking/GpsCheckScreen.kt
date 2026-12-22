package com.bagelorb.dudepark.feature.tracking

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import java.util.Locale

/** Stateful entry point: wires the ViewModel and the system permission dialog to [GpsCheckContent]. */
@Composable
fun GpsCheckScreen(viewModel: GpsCheckViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { viewModel.onPermissionResult() }

    LaunchedEffect(state.permissionPromptPending) {
        if (state.permissionPromptPending) {
            viewModel.onPermissionPromptShown()
            permissionLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            )
        }
    }

    GpsCheckContent(state, onRefresh = viewModel::refresh, modifier = modifier)
}

@Composable
fun GpsCheckContent(state: GpsCheckUiState, onRefresh: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.safeDrawingPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(statusText(state.status)), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            val loc = state.loc
            Text(
                stringResource(R.string.gps_latitude, loc?.let { coordinate(it.latitude) } ?: stringResource(R.string.gps_no_value)),
                style = MaterialTheme.typography.headlineMedium,
            )
            Text(
                stringResource(R.string.gps_longitude, loc?.let { coordinate(it.longitude) } ?: stringResource(R.string.gps_no_value)),
                style = MaterialTheme.typography.headlineMedium,
            )
            if (loc != null) {
                val accuracy = loc.accuracyMeters
                    ?.let { stringResource(R.string.gps_accuracy, it) }
                    ?: stringResource(R.string.gps_accuracy_unknown)
                Text(
                    stringResource(R.string.gps_details, accuracy, state.locAgeSeconds ?: 0L, loc.provider),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Button(onClick = onRefresh, enabled = !state.isSearching) {
                Text(stringResource(R.string.gps_refresh))
            }
        }
    }
}

private fun coordinate(value: Double) = String.format(Locale.US, "%.6f", value)

@StringRes
private fun statusText(status: GpsStatus): Int = when (status) {
    GpsStatus.Idle -> R.string.gps_status_idle
    GpsStatus.WaitingForPermission -> R.string.gps_status_waiting_for_permission
    GpsStatus.ApproximateOnly -> R.string.gps_status_approximate_only
    GpsStatus.PermissionDenied -> R.string.gps_status_permission_denied
    GpsStatus.GpsOff -> R.string.gps_status_gps_off
    GpsStatus.Searching -> R.string.gps_status_searching
    GpsStatus.LocReceived -> R.string.gps_status_loc_received
    GpsStatus.NoLoc -> R.string.gps_status_no_loc
    GpsStatus.TimedOut -> R.string.gps_status_timed_out
}
