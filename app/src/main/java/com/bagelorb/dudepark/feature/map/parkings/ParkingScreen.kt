package com.bagelorb.dudepark.feature.map.parkings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.ui.PinBadge
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.cameraFor

/** What can be done to the parking here, and taken back. Only a park pin has a [vehicle]. */
class ParkingEdits(
    val swaps: SwapEdits,
    val details: DetailsEdits,
    val vehicle: VehicleEdits?,
    /** Whether the location of what has left can be changed too, as on Home. */
    val changesWhatLeft: Boolean = false,
    /** Stops following the vehicle; null where that isn't offered, as on the page of one parking. */
    val onRemoveVehicle: (() -> Unit)? = null,
)

/** What the details of a parking are shown from; the [vehicle] only for a park pin. */
class ParkingViewModels(
    val parking: ParkingViewModel,
    val details: DetailsViewModel,
    val vehicle: VehicleViewModel?,
    val choosing: ChooserViewModels,
)

/** The details of one parking: what stands there and its last trip, and what to do when it is wrong. */
@Composable
fun ParkingScreen(viewModels: ParkingViewModels, modifier: Modifier = Modifier) {
    val viewModel = viewModels.parking
    val detailsViewModel = viewModels.details
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val details by detailsViewModel.uiState.collectAsStateWithLifecycle()
    val mine by viewModels.choosing.myLocation.uiState.collectAsStateWithLifecycle()
    val map = rememberSaveable(saver = ParkingMapState.Saver) { ParkingMapState() }
    val picker = rememberPicturePicker(detailsViewModel::usePhoto)
    val vehicle = viewModels.vehicle?.let { vehicleEditsOf(it) }
    val onStopMoving = {
        map.goBack() // it may have been moved
        detailsViewModel.stopMoving()
    }
    BackHandler(enabled = details.isMoving, onBack = onStopMoving)
    var showsTrip by rememberSaveable { mutableStateOf(true) }
    Column(modifier.fillMaxSize()) {
        val parking = state.parking
        if (parking != null) {
            val me = newestOf(state.latestLoc, mine.loc)
            val place = parking.place.toGeoPoint()
            val ring = RingOnMap(map, state.ring)
            val shownRing = ring.takeIf { details.isMoving }
            val begin = ChooserBegin(place, isCloseUp = true, ring.beginMeters)
            val camera = when {
                details.isMoving -> chooserCameraOf(begin, null, map, viewModels.choosing) {}
                showsTrip -> cameraFor(state.way + place)
                else -> CameraTarget.Single(place)
            }
            val follows = state.followed(showsTrip, details.isMoving)
            Box(Modifier.fillMaxWidth().weight(if (details.isMoving) 1f else MAP_SHARE)) {
                val markers = markersOf(state, details.isMoving)
                ParkingMap(
                    markers, me, camera, Modifier.fillMaxSize().dragsRing(shownRing), map, way = state.way, follows = follows,
                ) { marker ->
                    // Its own pin: it is where it was, as on Home.
                    if (details.isMoving && marker == markers.last()) onStopMoving()
                }
                OverMap(map, shownRing, viewModels.choosing, about = showsTrip to place)
            }
            if (details.isMoving) {
                Moving({ ring.place()?.let { detailsViewModel.move(parking, it) } }, onStopMoving, Modifier.padding(16.dp))
                return@Column
            }
        }
        val detailsEdits = DetailsEdits(
            onMove = {
                map.goBack()
                viewModels.choosing.search.clear()
                detailsViewModel.startMoving()
            },
            onUndoMove = { parking?.let(detailsViewModel::undoMove) },
            detailsViewModel::setNote, detailsViewModel::removePhoto, picker,
        )
        val swaps = SwapEdits(viewModel::swap, viewModel::undoSwap)
        val edits = ParkingEdits(swaps, detailsEdits, vehicle)
        ParkingContent(state, details, edits, TripOnMap(showsTrip) { showsTrip = it }, Modifier.weight(1f))
    }
}

/** What the camera follows: a trip that is still growing, while the map [shows][showsTrip] it. */
private fun ParkingUiState.followed(showsTrip: Boolean, isMoving: Boolean): Any? =
    parking?.source?.takeIf { isUnderWay && showsTrip && !isMoving }

/** What lies over the [map] of a parking: the chooser with its [ring] while the pin is moved, else only *My location*. */
@Composable
private fun BoxScope.OverMap(map: ParkingMapState, ring: RingOnMap?, choosing: ChooserViewModels, about: Any) {
    if (ring != null) {
        LocationChooser(map, ring, choosing, onLetGo = {})
    } else {
        MyLocationButton(choosing.myLocation, map, Modifier.align(Alignment.BottomEnd).padding(8.dp), about = about)
    }
}

/** The map's height as a share of that of the text below it. */
private const val MAP_SHARE = 0.6f

/** Whether the map shows all of the trip instead of only where it ended, and how to change that. */
internal class TripOnMap(val isShown: Boolean, val onChange: (Boolean) -> Unit)

@Composable
internal fun ParkingContent(
    state: ParkingUiState,
    details: DetailsUiState,
    edits: ParkingEdits,
    tripOnMap: TripOnMap,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val parking = state.parking ?: return@Column
        var isVehicleOpen by rememberSaveable { mutableStateOf(false) }
        val onIcon = { isVehicleOpen = !isVehicleOpen }
        PinAndName(state, parking, isVehicleOpen, onIcon.takeIf { edits.vehicleAt(parking) != null })
        Parked(state, parking)
        ParkingAbout(AboutParking(state, details, edits), parking, isVehicleOpen, onCloseVehicle = { isVehicleOpen = false }, tripOnMap)
    }
}

/** What is known of a parking, what can be done to it and where it leads. */
class AboutParking(val state: ParkingUiState, val details: DetailsUiState, val edits: ParkingEdits)

/** Only the vehicle at a pin can be edited. */
internal fun ParkingEdits.vehicleAt(parking: Parking): VehicleEdits? = vehicle?.takeIf { parking.source is ParkingSource.Pin }

/**
 * All about [parking] but what it is and since when, which stands above it: the editor of its vehicle while [isVehicleOpen], the last trip,
 * and what the user adds and corrects. Without [tripOnMap] the map decides by itself what it shows of the trip.
 */
@Composable
internal fun ParkingAbout(
    about: AboutParking,
    parking: Parking,
    isVehicleOpen: Boolean,
    onCloseVehicle: () -> Unit,
    tripOnMap: TripOnMap?,
) {
    val (state, edits) = about.state to about.edits
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val vehicle = edits.vehicleAt(parking)
        if (vehicle != null && isVehicleOpen) VehicleEditor(vehicle, onCloseVehicle)
        if (parking.transport != null) {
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
        VehicleSwap(state, parking, swaps)
        // What isn't there any more, or was never set, has no place to correct, but on Home it can be parked elsewhere.
        if (state.canMove || edits.changesWhatLeft) {
            TextButton(onClick = edits.details.onMove) { Text(stringResource(R.string.change_location)) }
        }
        if (parking.source !is ParkingSource.RideEnd) Details(about.details, parking, edits.details)
    }
}

/** What stands there. Its icon is a button when there is something to do [onIcon], which [isOpen] or not. */
@Composable
private fun PinAndName(state: ParkingUiState, parking: Parking, isOpen: Boolean, onIcon: (() -> Unit)?) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val look = parking.look(state.looks)
        val isLeft = parking.leftMillis != null
        if (onIcon == null) PinBadge(look, size = 56.dp, isFaded = isLeft) else EditablePinBadge(look, isLeft, isOpen, onIcon)
        Column {
            Text(nameText(parking), style = MaterialTheme.typography.titleLarge)
            PlateText(parking)
        }
    }
}

/** Since when it stands there, how far that is, and the way to it. */
@Composable
private fun Parked(state: ParkingUiState, parking: Parking) {
    Text(agoText(parking.timeMillis), style = MaterialTheme.typography.bodyLarge)
    parking.leftMillis?.let { Text(stringResource(R.string.parking_left_at, momentText(it))) }
    state.latestLoc?.let { Text(distanceText(parking, it), style = MaterialTheme.typography.bodyMedium) }
    val context = LocalContext.current
    Button(onClick = { context.navigateTo(parking) }) { Text(stringResource(R.string.parking_navigate)) }
}

/** The trip that ended here, or that its vehicle is making now. */
@Composable
private fun Trip(search: TripSearch, onMap: TripOnMap?) {
    val trip = (search as? TripSearch.Done)?.trip
    val title = if (trip?.isUnderWay == true) R.string.parking_current_trip else R.string.parking_last_trip
    Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
    if (trip == null) {
        Text(stringResource(if (search is TripSearch.Running) R.string.parking_trip_searching else R.string.parking_trip_none))
        return
    }
    Text(tripTimesText(trip), style = MaterialTheme.typography.bodyLarge)
    Text(tripLengthText(trip), style = MaterialTheme.typography.bodyMedium)
    if (onMap == null) return
    TextButton(onClick = { onMap.onChange(!onMap.isShown) }) {
        Text(stringResource(if (onMap.isShown) R.string.parking_trip_hide else R.string.parking_trip_show))
    }
}
