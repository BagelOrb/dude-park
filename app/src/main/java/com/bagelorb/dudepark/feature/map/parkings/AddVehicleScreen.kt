package com.bagelorb.dudepark.feature.map.parkings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.ui.PinBadge
import com.bagelorb.dudepark.domain.parkings.Parking

/** What one does to add a vehicle. */
class AddVehicleActions(
    val onTransport: (Transport) -> Unit,
    val onName: (String) -> Unit,
    val onPlate: (String) -> Unit,
    /** One of the detected places was chosen. */
    val onPick: (Parking) -> Unit,
    /** The list of the detected places came into view. */
    val onUnfold: () -> Unit,
    val onAdd: () -> Unit,
)

/** A map around the phone, to choose where the vehicle stands as in *Change location*, and what to call it. */
@Composable
fun AddVehicleScreen(viewModel: AddVehicleViewModel, choosing: ChooserViewModels, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val mine by choosing.myLocation.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.isDone) { if (state.isDone) onDone() }
    LocationPermission(state.permissionPromptPending, viewModel::onPermissionPromptShown, viewModel::onPermissionResult)
    val map = rememberSaveable(saver = ParkingMapState.Saver) { ParkingMapState() }
    val ring = RingOnMap(map, state.ring)
    val shownRing = ring.takeIf { state.chosen == null }
    val onPick = { parking: Parking ->
        map.bringUnderPin(parking)
        viewModel.choose(parking)
    }
    val onLetGo = { viewModel.choose(null) }
    val actions = AddVehicleActions(
        viewModel::chooseTransport, viewModel::rename, viewModel::setPlate, onPick,
        onUnfold = { map.bringInView(state.places) },
        onAdd = { (state.chosen?.place ?: ring.place())?.let(viewModel::addAt) },
    )
    MapAndForm(
        modifier,
        map = {
            val begin = ChooserBegin(newestOf(state.latestLoc), isCloseUp = false, ring.beginMeters)
            val camera = chooserCameraOf(begin, state.chosen, map, choosing, onLetGo)
            val places = state.places.orEmpty()
            val me = newestOf(state.latestLoc, mine.loc)
            ParkingMap(numbered(places, state.ring), me, camera, Modifier.fillMaxSize().dragsRing(shownRing), map) { marker ->
                if (marker is PinMarker.Numbered) places.getOrNull(marker.number - 1)?.let(onPick)
            }
            LocationChooser(map, shownRing, choosing, onLetGo)
        },
        form = { AddVehicleContent(state, actions) },
    )
}

/** The [form] is as high as it needs, but always leaves half of what is above the keyboard to the [map] with its address bar. */
@Composable
internal fun MapAndForm(modifier: Modifier = Modifier, map: @Composable () -> Unit, form: @Composable () -> Unit) {
    BoxWithConstraints(modifier.fillMaxSize().imePadding()) {
        val half = maxHeight / 2
        Column {
            Box(Modifier.fillMaxWidth().weight(1f)) { map() }
            Box(Modifier.heightIn(max = half)) { form() }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AddVehicleContent(state: AddVehicleUiState, actions: AddVehicleActions, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        Column(Modifier.navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Transport.entries.forEach { transport ->
                    FilterChip(
                        selected = transport == state.transport,
                        onClick = { actions.onTransport(transport) },
                        label = { Text(nameText(vehicle = null, transport)) },
                        leadingIcon = { state.looks[transport]?.let { PinBadge(it, size = 24.dp) } },
                    )
                }
            }
            NameAndPlate(
                name = { modifier ->
                    OutlinedTextField(
                        value = state.name,
                        onValueChange = actions.onName,
                        modifier = modifier,
                        label = { Text(stringResource(R.string.add_name)) },
                        singleLine = true,
                    )
                },
                plate = { PlateField(state.plate, actions.onPlate, it) },
            )
            if (state.isRefused) Text(stringResource(R.string.add_refused), color = MaterialTheme.colorScheme.error)
            Button(onClick = actions.onAdd) { Text(stringResource(R.string.add_here)) }
            DetectedPlaces(state.places, state.chosen, actions.onUnfold, actions.onPick)
        }
    }
}
