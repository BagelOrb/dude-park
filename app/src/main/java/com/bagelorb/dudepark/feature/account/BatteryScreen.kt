package com.bagelorb.dudepark.feature.account

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R

/** The battery use screen: an estimate of what recording took in the last 24 hours, in percent of this phone's battery. */
@Composable
fun BatteryScreen(viewModel: BatteryViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        viewModel.onResumed()
        onPauseOrDispose { }
    }
    Column(Modifier.fillMaxSize()) {
        state?.let { shown ->
            UseRow(R.string.battery_last_day, null, percent(shown.use.totalPercent))
            UseRow(R.string.battery_gps, stringResource(R.string.battery_locs, shown.polledLocs), percent(shown.use.gpsPercent))
            UseRow(
                R.string.battery_estimates, stringResource(R.string.battery_estimate_count, shown.estimates),
                percent(shown.use.estimatesPercent),
            )
            UseRow(R.string.battery_capacity, null, stringResource(R.string.battery_mah, shown.use.capacityMah))
        }
    }
}

@Composable
private fun percent(value: Double) = stringResource(R.string.battery_percent, value)

@Composable
private fun UseRow(title: Int, detail: String?, value: String) = ListItem(
    headlineContent = { Text(stringResource(title)) },
    supportingContent = detail?.let { { Text(it) } },
    trailingContent = { Text(value) },
)
