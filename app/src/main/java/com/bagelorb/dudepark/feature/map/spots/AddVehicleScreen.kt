package com.bagelorb.dudepark.feature.map.spots

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.location.PlaceAnswer
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.ui.PinBadge
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.metersBetween
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.GeoPoint
import kotlin.math.cos

/** What one does to add a vehicle. */
class AddVehicleActions(
    val onTransport: (Transport) -> Unit,
    val onName: (String) -> Unit,
    /** Null to point out a place after all. */
    val onChoose: (ParkingSpot?) -> Unit,
    val onAdd: () -> Unit,
    val onAddWithoutPlace: () -> Unit,
)

/** A map around the phone, with a pin to put where the vehicle stands and the places the app found, and what to call it. */
@Composable
fun AddVehicleScreen(
    viewModel: AddVehicleViewModel,
    myLocation: MyLocationViewModel,
    search: PlaceSearchViewModel,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val mine by myLocation.uiState.collectAsStateWithLifecycle()
    val searching by search.uiState.collectAsStateWithLifecycle()
    // What was asked for last is where the map goes.
    LaunchedEffect(mine.isSearching) { if (mine.isSearching) search.stop() }
    val choose = { spot: ParkingSpot? ->
        search.stop()
        viewModel.choose(spot)
    }
    LaunchedEffect(state.isDone) { if (state.isDone) onDone() }
    LocationPermission(state.permissionPromptPending, viewModel::onPermissionPromptShown, viewModel::onPermissionResult)
    val map = rememberSaveable(saver = SpotMapState.Saver) { SpotMapState() }
    val actions = AddVehicleActions(
        viewModel::chooseTransport, viewModel::rename, choose,
        onAdd = { (map.centre() ?: state.chosen?.place?.toGeoPoint())?.let { viewModel.addAt(Place(it.latitude, it.longitude)) } },
        viewModel::addWithoutPlace,
    )
    Column(modifier.fillMaxSize().imePadding()) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            val sought = searching.answer as? PlaceAnswer.Found
            val camera = addCameraOf(state, newestOf(state.latestLoc), newestOf(mine.loc), map, sought) {
                viewModel.choose(null)
                search.onAnswered()
            }
            SpotMap(addMarkersOf(state), newestOf(state.latestLoc, mine.loc), camera, Modifier.fillMaxSize(), map) { marker ->
                if (marker is SpotMarker.Numbered) choose(state.places?.getOrNull(marker.number - 1))
            }
            if (state.chosen == null) {
                Crosshair(Modifier.align(Alignment.Center))
                MyLocationButton(myLocation, map, Modifier.align(Alignment.BottomEnd).padding(8.dp))
            }
            // The end stays free for the compass.
            PlaceSearchField(search, map, myLocation::stop, Modifier.align(Alignment.TopStart).padding(8.dp).padding(end = 48.dp))
        }
        AddVehicleContent(state, actions, Modifier.weight(1f))
    }
}

/** The numbers stay those of the list; the chosen place has the pin it will have. */
internal fun addMarkersOf(state: AddVehicleUiState): List<SpotMarker> = state.places.orEmpty().mapIndexed { index, spot ->
    val position = spot.place.toGeoPoint()
    if (spot.source == state.chosen?.source) SpotMarker.Pin(position, state.look) else SpotMarker.Numbered(position, index + 1)
}

/**
 * The chosen place, or [AddVehicleUiState.mapMeters] around [me]. A better loc only moves the map as long as the user hasn't, and neither
 * does turning the screen. Once the user [asked] for their location the map is theirs: that only sets where a map without a start begins.
 * A place that was [sought] is a new start, also instead of the chosen place, which [onSought] should let go of.
 */
@Composable
internal fun addCameraOf(
    state: AddVehicleUiState,
    me: GeoPoint?,
    asked: GeoPoint?,
    map: SpotMapState,
    sought: PlaceAnswer.Found?,
    onSought: () -> Unit,
): CameraTarget? {
    val surroundingsOf = { point: GeoPoint -> around(point, state.mapMeters.toDouble()) }
    var start by remember { mutableStateOf<CameraTarget?>(map.before?.let(surroundingsOf)) }
    // The loc that the map went to last; kept when the screen is turned, to still tell whether the user moved it since.
    var followed by rememberSaveable(stateSaver = GeoPointSaver) { mutableStateOf(null) }
    var isSought by rememberSaveable { mutableStateOf(false) }
    // The newest loc of the button when the place was sought: only a newer one says that the user went on from there.
    var askedBefore by rememberSaveable(stateSaver = GeoPointSaver) { mutableStateOf(null) }
    LaunchedEffect(sought) {
        if (sought == null) return@LaunchedEffect
        val point = sought.place.toGeoPoint()
        start = if (sought.isExact) CameraTarget.Single(point) else surroundingsOf(point)
        isSought = true
        askedBefore = asked
        map.goTo(point)
        onSought()
    }
    LaunchedEffect(me, asked, state.chosen) {
        if (isSought && asked == askedBefore) return@LaunchedEffect
        if (asked != null) {
            // While the map shows the chosen place this doesn't move it; it is where to go back to.
            if (start == null || state.chosen != null) start = surroundingsOf(asked)
            return@LaunchedEffect
        }
        if (me == null || isMoved(followed, map.centre() ?: map.before, state.mapMeters)) return@LaunchedEffect
        followed = me
        start = surroundingsOf(me)
    }
    return state.chosen?.let { CameraTarget.Single(it.place.toGeoPoint()) } ?: start
}

/** Whether the user moved a map of [mapMeters] wide that went to the loc [followed] and has its [centre] here now. */
internal fun isMoved(followed: GeoPoint?, centre: GeoPoint?, mapMeters: Int): Boolean =
    followed != null && centre != null && metersBetween(followed.toPlace(), centre.toPlace()) > mapMeters / MOVED_PART

/** The part of the map's width that it has to be off its start to count as moved by hand. */
private const val MOVED_PART = 50

private val GeoPointSaver = listSaver<GeoPoint?, Double>(
    save = { point -> point?.let { listOf(it.latitude, it.longitude) }.orEmpty() },
    restore = { if (it.isEmpty()) null else GeoPoint(it[0], it[1]) },
)

private fun GeoPoint.toPlace() = Place(latitude, longitude)

/** The square with [me] in the middle and sides of [meters]. */
internal fun around(me: GeoPoint, meters: Double): CameraTarget.Fit {
    val latitudes = meters / 2 / METERS_PER_DEGREE
    val longitudes = latitudes / cos(Math.toRadians(me.latitude))
    return CameraTarget.Fit(me.latitude - latitudes, me.longitude - longitudes, me.latitude + latitudes, me.longitude + longitudes)
}

private const val METERS_PER_DEGREE = 111_195.0

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AddVehicleContent(state: AddVehicleUiState, actions: AddVehicleActions, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
            OutlinedTextField(
                value = state.name,
                onValueChange = actions.onName,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.add_name)) },
                singleLine = true,
            )
            if (state.isRefused) Text(stringResource(R.string.add_refused), color = MaterialTheme.colorScheme.error)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = actions.onAdd) { Text(stringResource(R.string.add_here)) }
                TextButton(onClick = actions.onAddWithoutPlace) { Text(stringResource(R.string.add_without_place)) }
            }
            state.chosen?.let { Chosen(it) { actions.onChoose(null) } }
        }
        val places = state.places.orEmpty()
        if (places.isNotEmpty()) {
            Text(stringResource(R.string.add_places), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleMedium)
        }
        places.forEachIndexed { index, spot ->
            if (spot.source != state.chosen?.source) NumberedSpot(index + 1, spot, onClick = { actions.onChoose(spot) })
        }
    }
}

/** The place it will be at; pressing it goes back to the pin in the middle of the map. */
@Composable
private fun Chosen(spot: ParkingSpot, onUnchoose: () -> Unit) {
    InputChip(
        selected = true,
        onClick = onUnchoose,
        label = { Text(momentText(spot.timeMillis)) },
        trailingIcon = { Icon(Icons.Filled.Close, stringResource(R.string.add_unchoose), Modifier.size(18.dp)) },
    )
}
