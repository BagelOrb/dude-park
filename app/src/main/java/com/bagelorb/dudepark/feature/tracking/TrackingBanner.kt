package com.bagelorb.dudepark.feature.tracking

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R

/**
 * Says on another screen that nothing is recorded, why, and starts it; nothing while tracking runs. [onDetails] opens [TrackingScreen].
 * When it [is offered][isOffered] on that screen already, it only says what is wrong. It asks for the permissions in any case.
 */
@Composable
fun TrackingBanner(viewModel: TrackingViewModel, onDetails: () -> Unit, isOffered: Boolean, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TrackingPermissions(viewModel, state)
    if (isOffered && state.problem == null && state.failure == null) return
    TrackingBannerContent(state, viewModel::onStartClicked, onDetails, modifier)
}

@Composable
internal fun TrackingBannerContent(state: TrackingUiState, onStart: () -> Unit, onDetails: () -> Unit, modifier: Modifier = Modifier) {
    val problem = state.problem?.let(::problemText)
    if (!state.isLoaded || (state.isTracking && problem == null)) return
    val text = problem ?: state.failure?.let(::failureText) ?: R.string.banner_tracking_off
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(start = 16.dp, top = 12.dp, end = 8.dp)) {
            Text(stringResource(text))
            Row {
                if (!state.isTracking) TextButton(onClick = onStart) { Text(stringResource(R.string.home_start)) }
                TextButton(onClick = onDetails) { Text(stringResource(R.string.banner_details)) }
            }
        }
    }
}
