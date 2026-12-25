package com.bagelorb.dudepark.feature.map.spots

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.domain.spots.ParkingSpot

/** What the sheet on the home map does. */
class HomeSheetActions(
    val onChoose: (ParkingSpot) -> Unit,
    val onMode: (HomeMode) -> Unit,
    val onItWasHere: (ParkingSpot) -> Unit,
    val onDetails: (ParkingSpot) -> Unit,
    /** The place in the middle of the map is where it is parked. */
    val onParkHere: () -> Unit,
)

/** The part of the sheet that is always in view: the answer and what one does with it, or how to point out the place. */
@Composable
internal fun HomeAnswer(state: HomeUiState, actions: HomeSheetActions, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val shown = state.shown
        when {
            state.mode == HomeMode.PLACING -> Placing(actions)
            state.current == null -> Text(stringResource(R.string.home_loading))
            shown == null -> NoSpot(actions)
            else -> Answer(state, shown, actions)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Answer(state: HomeUiState, shown: ParkingSpot, actions: HomeSheetActions) {
    if (state.answers.size > 1) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.answers.forEach { spot ->
                FilterChip(
                    selected = spot.source == shown.source,
                    onClick = { actions.onChoose(spot) },
                    label = { Text(stringResource(kindOf(spot))) },
                )
            }
        }
    }
    Text(stringResource(titleOf(shown)), style = MaterialTheme.typography.titleLarge)
    Text(agoText(shown.leftMillis ?: shown.timeMillis), style = MaterialTheme.typography.bodyLarge)
    state.latestLoc?.let { Text(distanceText(shown, it), style = MaterialTheme.typography.bodyMedium) }
    val context = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { context.navigateTo(shown) }) { Text(stringResource(R.string.spot_navigate)) }
        TextButton(onClick = { actions.onMode(HomeMode.OTHERS) }) { Text(stringResource(R.string.home_not_here)) }
        TextButton(onClick = { actions.onDetails(shown) }) { Text(stringResource(R.string.home_details)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoSpot(actions: HomeSheetActions) {
    Text(stringResource(R.string.home_no_spot), style = MaterialTheme.typography.titleLarge)
    Text(stringResource(R.string.home_no_spot_explained), style = MaterialTheme.typography.bodyMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { actions.onMode(HomeMode.PLACING) }) { Text(stringResource(R.string.home_place_by_hand)) }
        TextButton(onClick = { actions.onMode(HomeMode.OTHERS) }) { Text(stringResource(R.string.home_possible_spots)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Placing(actions: HomeSheetActions) {
    Text(stringResource(R.string.home_placing), style = MaterialTheme.typography.titleLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = actions.onParkHere) { Text(stringResource(R.string.home_park_here)) }
        TextButton(onClick = { actions.onMode(HomeMode.ANSWER) }) { Text(stringResource(R.string.settings_cancel)) }
    }
}

/** The part of the sheet below the answer: the other possible spots, numbered as on the map. */
@Composable
internal fun OtherSpots(state: HomeUiState, actions: HomeSheetActions, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        HorizontalDivider()
        val others = state.others
        val title = when {
            others == null -> R.string.home_others_searching
            others.isEmpty() -> R.string.home_others_none
            else -> R.string.home_others
        }
        Text(stringResource(title), Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
        others.orEmpty().forEachIndexed { index, spot -> OtherSpot(index + 1, spot, actions) }
        TextButton(onClick = { actions.onMode(HomeMode.PLACING) }, Modifier.padding(horizontal = 8.dp)) {
            Text(stringResource(R.string.home_somewhere_else))
        }
    }
}

@Composable
private fun OtherSpot(number: Int, spot: ParkingSpot, actions: HomeSheetActions) {
    Row(
        Modifier.fillMaxWidth().clickable { actions.onDetails(spot) }.padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(Modifier.size(28.dp), shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
            Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) { Text(number.toString()) }
        }
        Column(Modifier.weight(1f)) {
            Text(momentText(spot.timeMillis), style = MaterialTheme.typography.bodyLarge)
            val about = listOfNotNull(stringResource(kindOf(spot)), stayText(spot)).joinToString(" · ")
            Text(about, style = MaterialTheme.typography.bodyMedium)
        }
        TextButton(onClick = { actions.onItWasHere(spot) }) { Text(stringResource(R.string.home_it_was_here)) }
    }
}
