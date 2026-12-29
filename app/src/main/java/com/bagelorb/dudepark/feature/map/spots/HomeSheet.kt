package com.bagelorb.dudepark.feature.map.spots

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.ui.PinBadge
import com.bagelorb.dudepark.core.ui.dashedCircle
import com.bagelorb.dudepark.domain.spots.ParkingSpot

/** What the sheet on the home map does. */
class HomeSheetActions(
    val onChoose: (HomeAnswer) -> Unit,
    val onMode: (HomeMode) -> Unit,
    val onItWasHere: (ParkingSpot) -> Unit,
    val onDetails: (ParkingSpot) -> Unit,
    /** The place in the middle of the map is where it is parked. */
    val onParkHere: () -> Unit,
    val onAdd: () -> Unit,
    /** Starts looking for where a drive or ride ends; null while the app does that already. */
    val onFind: (() -> Unit)?,
    val onRemove: (Vehicle) -> Unit,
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

@Composable
private fun Answer(state: HomeUiState, shown: HomeAnswer, actions: HomeSheetActions) {
    if (state.answers.size > 1) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.answers.forEach { answer ->
                FilterChip(
                    selected = answer.key == shown.key,
                    onClick = { actions.onChoose(answer) },
                    label = { Text(nameText(answer)) },
                    leadingIcon = { PinBadge(answer.look(state.looks), size = 24.dp, isFaded = answer.isLeft) },
                )
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        PinBadge(shown.look(state.looks), isFaded = shown.isLeft)
        Column {
            Text(nameText(shown), style = MaterialTheme.typography.titleLarge)
            when (shown) {
                is HomeAnswer.At -> Text(sinceText(shown.spot), style = MaterialTheme.typography.bodyLarge)
                is HomeAnswer.NoPlace -> Text(stringResource(R.string.home_unplaced), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
    when (shown) {
        is HomeAnswer.At -> At(state, shown.spot, actions)
        is HomeAnswer.NoPlace -> PointOut(shown.vehicle, actions)
    }
}

private val HomeAnswer.isLeft: Boolean get() = this is HomeAnswer.At && spot.leftMillis != null

@Composable
private fun nameText(answer: HomeAnswer): String = when (answer) {
    is HomeAnswer.At -> nameText(answer.spot)
    is HomeAnswer.NoPlace -> nameText(answer.vehicle, answer.vehicle.transport)
}

/** When it was parked, or when it left. */
@Composable
private fun sinceText(spot: ParkingSpot): String =
    spot.leftMillis?.let { stringResource(R.string.spot_left_at, agoText(it)) } ?: agoText(spot.timeMillis)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun At(state: HomeUiState, spot: ParkingSpot, actions: HomeSheetActions) {
    state.latestLoc?.let { Text(distanceText(spot, it), style = MaterialTheme.typography.bodyMedium) }
    val context = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { context.navigateTo(spot) }) { Text(stringResource(R.string.spot_navigate)) }
        if (spot.leftMillis != null) TextButton(onClick = { actions.onItWasHere(spot) }) { Text(stringResource(R.string.home_still_here)) }
        TextButton(onClick = { actions.onMode(HomeMode.OTHERS) }) { Text(stringResource(R.string.home_not_here)) }
        TextButton(onClick = { actions.onDetails(spot) }) { Text(stringResource(R.string.home_details)) }
    }
}

/** The ways to say where something is that the app has no place for. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PointOut(vehicle: Vehicle, actions: HomeSheetActions) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { actions.onMode(HomeMode.PLACING) }) { Text(stringResource(R.string.home_place_by_hand)) }
        TextButton(onClick = { actions.onMode(HomeMode.OTHERS) }) { Text(stringResource(R.string.home_possible_spots)) }
        RemoveVehicle(nameText(vehicle, vehicle.transport)) { actions.onRemove(vehicle) }
    }
}

/** Before the app knows anything. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoSpot(actions: HomeSheetActions) {
    Text(stringResource(R.string.home_no_spot), style = MaterialTheme.typography.titleLarge)
    Text(stringResource(R.string.home_no_spot_explained), style = MaterialTheme.typography.bodyMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = actions.onAdd) { Text(stringResource(R.string.add_title)) }
        if (actions.onFind != null) {
            TextButton(onClick = actions.onFind) { Text(stringResource(R.string.home_find_it)) }
        } else {
            TextButton(onClick = { actions.onMode(HomeMode.OTHERS) }) { Text(stringResource(R.string.home_possible_spots)) }
        }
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

/** The part of the sheet below the answer: the other places, numbered and dashed as on the map. */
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
        others.orEmpty().forEachIndexed { index, spot ->
            NumberedSpot(index + 1, spot, onClick = { actions.onDetails(spot) }) {
                TextButton(onClick = { actions.onItWasHere(spot) }) { Text(stringResource(R.string.home_it_was_here)) }
            }
        }
        TextButton(onClick = { actions.onMode(HomeMode.PLACING) }, Modifier.padding(horizontal = 8.dp)) {
            Text(stringResource(R.string.home_somewhere_else))
        }
    }
}

/** One of the other places, with its [number] on the map, and [trailing] what else one can do with it. */
@Composable
internal fun NumberedSpot(number: Int, spot: ParkingSpot, onClick: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp).dashedCircle(MaterialTheme.colorScheme.onSurfaceVariant), contentAlignment = Alignment.Center) {
            Text(number.toString())
        }
        Column(Modifier.weight(1f)) {
            Text(momentText(spot.timeMillis), style = MaterialTheme.typography.bodyLarge)
            val about = listOfNotNull(nameText(spot), stayText(spot)).joinToString(" · ")
            Text(about, style = MaterialTheme.typography.bodyMedium)
        }
        trailing()
    }
}
