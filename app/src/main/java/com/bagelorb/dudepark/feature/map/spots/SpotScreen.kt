package com.bagelorb.dudepark.feature.map.spots

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.ui.ActivityColors
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.StoryStep
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.GeoPoint

/** Where the details of a spot lead. */
class SpotLinks(val onAdjustDetection: () -> Unit, val onRawData: (ParkingSpot) -> Unit)

/** What can be done to the spot here, and taken back. */
class SpotEdits(val onRemove: () -> Unit, val onUndo: () -> Unit)

/** The details of one spot: where it is, what was done before and after parking there, and what to do when it is wrong. */
@Composable
fun SpotScreen(viewModel: SpotViewModel, links: SpotLinks, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Column(modifier.fillMaxSize()) {
        val spot = state.spot
        if (spot != null) {
            val me = state.latestLoc?.let { GeoPoint(it.latitude, it.longitude) }
            val camera = CameraTarget.Single(spot.place.toGeoPoint())
            SpotMap(listOf(pinOf(spot, state.looks)), me, camera, Modifier.fillMaxWidth().weight(MAP_SHARE))
        }
        SpotContent(state, SpotEdits(viewModel::remove, viewModel::undoRemoval), links, Modifier.weight(1f))
    }
}

/** The map's height as a share of that of the text below it. */
private const val MAP_SHARE = 0.6f

@Composable
internal fun SpotContent(state: SpotUiState, edits: SpotEdits, links: SpotLinks, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val spot = state.spot
        if (spot == null) {
            if (state.removal != null) {
                Text(stringResource(R.string.spot_removed), style = MaterialTheme.typography.bodyLarge)
                Button(onClick = edits.onUndo) { Text(stringResource(R.string.map_edit_undo)) }
            }
            return@Column
        }
        Text(stringResource(titleOf(spot)), style = MaterialTheme.typography.titleLarge)
        Text(agoText(spot.timeMillis), style = MaterialTheme.typography.bodyLarge)
        spot.leftMillis?.let { Text(stringResource(R.string.spot_left_at, momentText(it))) }
        state.latestLoc?.let { Text(distanceText(spot, it), style = MaterialTheme.typography.bodyMedium) }
        val context = LocalContext.current
        Button(onClick = { context.navigateTo(spot) }) { Text(stringResource(R.string.spot_navigate)) }
        HorizontalDivider()
        Story(state.story)
        HorizontalDivider()
        SpotEnds(state, spot, edits.onRemove, links)
    }
}

/** What leads on from here: correcting it, and one level deeper the settings and the raw data. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpotEnds(state: SpotUiState, spot: ParkingSpot, onRemove: () -> Unit, links: SpotLinks) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.canRemove) TextButton(onClick = onRemove) { Text(stringResource(R.string.spot_remove)) }
        TextButton(onClick = links.onAdjustDetection) { Text(stringResource(R.string.spot_adjust_detection)) }
        if (state.developerMode) TextButton(onClick = { links.onRawData(spot) }) { Text(stringResource(R.string.spot_raw_data)) }
    }
}

@Composable
private fun Story(steps: List<StoryStep>?) {
    Text(stringResource(R.string.spot_why), style = MaterialTheme.typography.titleMedium)
    if (steps == null) {
        Text(stringResource(R.string.spot_story_searching))
        return
    }
    steps.forEach { StoryRow(it) }
    if (steps.none { it is StoryStep.Activity }) Text(stringResource(R.string.spot_story_empty))
}

@Composable
private fun StoryRow(step: StoryStep) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val color = when (step) {
            is StoryStep.Activity -> Color(ActivityColors.fill(step.activityClass, dark = false))
            is StoryStep.Parked -> MaterialTheme.colorScheme.onSurface
        }
        Surface(Modifier.size(12.dp), shape = CircleShape, color = color) {}
        val text = when (step) {
            is StoryStep.Activity ->
                stringResource(storyText(step.activityClass), clockText(step.timeMillis), clockText(step.endMillis))
            is StoryStep.Parked -> stringResource(R.string.spot_story_parked, clockText(step.timeMillis))
        }
        Text(text, fontWeight = if (step is StoryStep.Parked) FontWeight.Bold else null)
    }
}
