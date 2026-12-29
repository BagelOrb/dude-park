package com.bagelorb.dudepark.feature.map.spots

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.bagelorb.dudepark.core.ui.PinBadge
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
import com.bagelorb.dudepark.domain.spots.StoryStep
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.cameraFor

/** Where the details of a spot lead. */
class SpotLinks(val onAdjustDetection: () -> Unit, val onRawData: (ParkingSpot) -> Unit)

/** What can be done to the spot here, and taken back. Only a park pin has a [vehicle]. */
class SpotEdits(
    val onRemove: () -> Unit,
    val onUndo: () -> Unit,
    val swaps: SwapEdits,
    val details: DetailsEdits,
    val vehicle: VehicleEdits?,
    /** Whether the location of what has left can be changed too, as on Home. */
    val changesWhatLeft: Boolean = false,
)

/** What the details of a spot are shown from; the [vehicle] only for a park pin. */
class SpotViewModels(
    val spot: SpotViewModel,
    val details: DetailsViewModel,
    val vehicle: VehicleViewModel?,
    val myLocation: MyLocationViewModel,
)

/** The details of one spot: what stands there and its last trip, what was done around parking it, and what to do when it is wrong. */
@Composable
fun SpotScreen(viewModels: SpotViewModels, links: SpotLinks, modifier: Modifier = Modifier) {
    val viewModel = viewModels.spot
    val detailsViewModel = viewModels.details
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val details by detailsViewModel.uiState.collectAsStateWithLifecycle()
    val mine by viewModels.myLocation.uiState.collectAsStateWithLifecycle()
    val map = rememberSaveable(saver = SpotMapState.Saver) { SpotMapState() }
    val picker = rememberPicturePicker(detailsViewModel::usePhoto)
    val vehicle = viewModels.vehicle?.let { vehicleEditsOf(it) }
    BackHandler(enabled = details.isMoving, onBack = detailsViewModel::stopMoving)
    var showsTrip by rememberSaveable { mutableStateOf(true) }
    Column(modifier.fillMaxSize()) {
        val spot = state.spot
        if (spot != null) {
            val me = newestOf(state.latestLoc, mine.loc)
            val place = spot.place.toGeoPoint()
            val camera = when {
                // After a rotation the place that was being chosen is still in the middle.
                details.isMoving -> CameraTarget.Single(map.before ?: place)
                showsTrip -> cameraFor(state.way + place)
                else -> CameraTarget.Single(place)
            }
            Box(Modifier.fillMaxWidth().weight(if (details.isMoving) 1f else MAP_SHARE)) {
                SpotMap(listOf(pinOf(spot, state.looks)), me, camera, Modifier.fillMaxSize(), map, way = state.way)
                if (details.isMoving) {
                    Crosshair(Modifier.align(Alignment.Center))
                    MyLocationButton(viewModels.myLocation, map, Modifier.align(Alignment.BottomEnd).padding(8.dp))
                }
            }
            if (details.isMoving) {
                val onDone = { map.centre()?.let { detailsViewModel.move(spot, Place(it.latitude, it.longitude)) } ?: Unit }
                Moving(onDone, detailsViewModel::stopMoving, Modifier.padding(16.dp))
                return@Column
            }
        }
        val detailsEdits = DetailsEdits(
            onMove = {
                map.goBack()
                detailsViewModel.startMoving()
            },
            onUndoMove = { spot?.let(detailsViewModel::undoMove) },
            detailsViewModel::setNote, detailsViewModel::removePhoto, picker,
        )
        val swaps = SwapEdits(viewModel::swap, viewModel::undoSwap)
        val edits = SpotEdits(viewModel::remove, viewModel::undoRemoval, swaps, detailsEdits, vehicle)
        SpotContent(state, details, edits, links, TripOnMap(showsTrip) { showsTrip = it }, Modifier.weight(1f))
    }
}

/** The map's height as a share of that of the text below it. */
private const val MAP_SHARE = 0.6f

/** Whether the map shows all of the last trip instead of only the spot, and how to change that. */
internal class TripOnMap(val isShown: Boolean, val onChange: (Boolean) -> Unit)

@Composable
internal fun SpotContent(
    state: SpotUiState,
    details: DetailsUiState,
    edits: SpotEdits,
    links: SpotLinks,
    tripOnMap: TripOnMap,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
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
        var isVehicleOpen by rememberSaveable { mutableStateOf(false) }
        val onIcon = { isVehicleOpen = !isVehicleOpen }
        PinAndName(state, spot, isVehicleOpen, onIcon.takeIf { edits.vehicleAt(spot) != null })
        Parked(state, spot)
        SpotAbout(AboutSpot(state, details, edits, links), spot, isVehicleOpen, onCloseVehicle = { isVehicleOpen = false }, tripOnMap)
    }
}

/** What is known of a spot, what can be done to it and where it leads. */
class AboutSpot(val state: SpotUiState, val details: DetailsUiState, val edits: SpotEdits, val links: SpotLinks)

/** Only the vehicle at a pin can be edited. */
internal fun SpotEdits.vehicleAt(spot: ParkingSpot): VehicleEdits? = vehicle?.takeIf { spot.source is SpotSource.Pin }

/**
 * All about [spot] but what it is and since when, which stands above it: the editor of its vehicle while [isVehicleOpen], the last trip,
 * what the user adds and corrects, and why the app thinks so. Without [tripOnMap] the map decides by itself what it shows of the trip.
 */
@Composable
internal fun SpotAbout(about: AboutSpot, spot: ParkingSpot, isVehicleOpen: Boolean, onCloseVehicle: () -> Unit, tripOnMap: TripOnMap?) {
    val (state, edits) = about.state to about.edits
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val vehicle = edits.vehicleAt(spot)
        if (vehicle != null && isVehicleOpen) VehicleEditor(vehicle, nameText(spot), onCloseVehicle)
        if (spot.transport != null) {
            Trip(state.trip, tripOnMap)
            HorizontalDivider()
        }
        val swaps = SwapEdits(
            onSwap = {
                onCloseVehicle() // it has the name of the one it was
                edits.swaps.onSwap(it)
            },
            onUndo = {
                onCloseVehicle()
                edits.swaps.onUndo()
            },
        )
        VehicleSwap(state, spot, swaps)
        // What isn't there any more, or was never set, has no place to correct, but on Home it can be parked elsewhere.
        if (state.canRemove || edits.changesWhatLeft) {
            TextButton(onClick = edits.details.onMove) { Text(stringResource(R.string.change_location)) }
        }
        if (spot.source !is SpotSource.RideEnd) Details(about.details, spot, edits.details)
        HorizontalDivider()
        Story(state.story)
        HorizontalDivider()
        SpotEnds(state, spot, edits.onRemove, about.links)
    }
}

/** What stands there. Its icon is a button when there is something to do [onIcon], which [isOpen] or not. */
@Composable
private fun PinAndName(state: SpotUiState, spot: ParkingSpot, isOpen: Boolean, onIcon: (() -> Unit)?) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val look = spot.look(state.looks)
        val isLeft = spot.leftMillis != null
        if (onIcon == null) PinBadge(look, size = 56.dp, isFaded = isLeft) else EditablePinBadge(look, isLeft, isOpen, onIcon)
        Text(nameText(spot), style = MaterialTheme.typography.titleLarge)
    }
}

/** Since when it stands there, how far that is, and the way to it. */
@Composable
private fun Parked(state: SpotUiState, spot: ParkingSpot) {
    Text(agoText(spot.timeMillis), style = MaterialTheme.typography.bodyLarge)
    spot.leftMillis?.let { Text(stringResource(R.string.spot_left_at, momentText(it))) }
    state.latestLoc?.let { Text(distanceText(spot, it), style = MaterialTheme.typography.bodyMedium) }
    val context = LocalContext.current
    Button(onClick = { context.navigateTo(spot) }) { Text(stringResource(R.string.spot_navigate)) }
}

/** The trip that ended here. */
@Composable
private fun Trip(search: TripSearch, onMap: TripOnMap?) {
    Text(stringResource(R.string.spot_last_trip), style = MaterialTheme.typography.titleMedium)
    val trip = (search as? TripSearch.Done)?.trip
    if (trip == null) {
        Text(stringResource(if (search is TripSearch.Running) R.string.spot_trip_searching else R.string.spot_trip_none))
        return
    }
    Text(tripTimesText(trip), style = MaterialTheme.typography.bodyLarge)
    Text(tripLengthText(trip), style = MaterialTheme.typography.bodyMedium)
    if (onMap == null) return
    TextButton(onClick = { onMap.onChange(!onMap.isShown) }) {
        Text(stringResource(if (onMap.isShown) R.string.spot_trip_hide else R.string.spot_trip_show))
    }
}

/** What leads on from here: correcting it, and one level deeper the settings and the raw data. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpotEnds(state: SpotUiState, spot: ParkingSpot, onRemove: () -> Unit, links: SpotLinks) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.canRemove) TextButton(onClick = onRemove) { Text(stringResource(R.string.spot_remove)) }
        TextButton(onClick = links.onAdjustDetection) { Text(stringResource(R.string.settings_page_parking)) }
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
