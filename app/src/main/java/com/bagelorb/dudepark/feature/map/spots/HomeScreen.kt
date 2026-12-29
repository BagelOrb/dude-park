package com.bagelorb.dudepark.feature.map.spots

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.BottomSheetScaffoldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.spots.SpotUndo
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
import com.bagelorb.dudepark.feature.map.GeoPoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop

/** Where the home screen leads. */
class HomeLinks(
    val onSpot: (SpotSource) -> Unit,
    val onAdd: () -> Unit,
    val onHistory: () -> Unit,
    val onSettings: () -> Unit,
    /** Starts looking for where a drive or ride ends; null while the app does that already. */
    val onFind: (() -> Unit)?,
)

/**
 * The home screen: a map with what is parked and a sheet about one of them on it. Pulling the sheet up, or *Other places*, lists the other
 * places, which appear on the same map. [banner] is what must be said above it all, such as that tracking is off; it gets whether the
 * app knows of nothing yet, so that the sheet offers to start it.
 */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    myLocation: MyLocationViewModel,
    links: HomeLinks,
    modifier: Modifier = Modifier,
    banner: @Composable (isFirst: Boolean) -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val mine by myLocation.uiState.collectAsStateWithLifecycle()
    val map = remember { SpotMapState() }
    val snackbar = remember { SnackbarHostState() }
    SpotEditSnackbar(viewModel.outcomes, snackbar, viewModel::undo)
    val actions = HomeSheetActions(
        onChoose = viewModel::choose,
        onMode = viewModel::setMode,
        onItWasHere = viewModel::correctTo,
        onDetails = { links.onSpot(it.source) },
        onParkHere = { map.centre()?.let { viewModel.placeAt(Place(it.latitude, it.longitude)) } },
        onAdd = links.onAdd,
        onFind = links.onFind,
        onRemove = viewModel::remove,
    )
    // Not over the Undo of what made it the user's own.
    if (state.asksOnlyOwn && snackbar.currentSnackbarData == null) OnlyOwnDialog(viewModel::showOnlyOwn)
    HomeContent(state, actions, links, snackbar, modifier, { banner(state.current != null && state.shown == null) }) { coveredPx ->
        // Without any spot the map starts where the phone was, but doesn't follow it: the user may be looking around.
        var start by remember { mutableStateOf<GeoPoint?>(null) }
        val me = newestOf(state.latestLoc, mine.loc)
        if (start == null) start = me
        val markers = markersOf(state)
        Box(Modifier.fillMaxSize()) {
            SpotMap(markers, me, cameraOf(state, start), Modifier.fillMaxSize(), map, coveredPx) { marker ->
                spotOf(marker, state)?.let { spot ->
                    if (marker is SpotMarker.Pin) viewModel.choose(HomeAnswer.At(spot)) // so that it is the shown one on coming back
                    links.onSpot(spot.source)
                }
            }
            if (state.mode == HomeMode.PLACING) {
                MyLocationButton(myLocation, map, Modifier.align(Alignment.BottomEnd).padding(8.dp))
            }
        }
    }
}

private fun spotOf(marker: SpotMarker, state: HomeUiState): ParkingSpot? = when (marker) {
    is SpotMarker.Numbered -> state.others?.getOrNull(marker.number - 1)
    is SpotMarker.Pin -> state.current?.spots.orEmpty().firstOrNull { it.place.toGeoPoint() == marker.position }
}

/** The home screen around its [map], which gets how many pixels of it the sheet covers. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeContent(
    state: HomeUiState,
    actions: HomeSheetActions,
    links: HomeLinks,
    snackbar: SnackbarHostState,
    modifier: Modifier = Modifier,
    banner: @Composable () -> Unit = {},
    map: @Composable (coveredPx: Float) -> Unit,
) {
    val density = LocalDensity.current
    var peekPx by remember { mutableIntStateOf(0) }
    var sheetPx by remember { mutableIntStateOf(0) }
    val screenPx = LocalWindowInfo.current.containerSize.height
    val scaffold = rememberBottomSheetScaffoldState(snackbarHostState = snackbar)
    SheetFollowsMode(scaffold, state.mode, actions.onMode)
    BackHandler(enabled = state.mode != HomeMode.ANSWER) { actions.onMode(HomeMode.ANSWER) }
    BottomSheetScaffold(
        sheetContent = {
            Column(Modifier.onSizeChanged { sheetPx = it.height }) {
                Column(Modifier.onSizeChanged { peekPx = it.height }, horizontalAlignment = Alignment.CenterHorizontally) {
                    BottomSheetDefaults.DragHandle()
                    HomeAnswer(state, actions, Modifier.padding(bottom = 8.dp).navigationBarsPadding())
                }
                if (state.mode != HomeMode.PLACING) {
                    val listHeight = with(density) { (screenPx * OTHERS_SHARE).toDp() }
                    OtherSpots(
                        state, actions,
                        Modifier.heightIn(max = listHeight).verticalScroll(rememberScrollState()).navigationBarsPadding(),
                    )
                }
            }
        },
        modifier = modifier,
        scaffoldState = scaffold,
        sheetPeekHeight = with(density) { peekPx.toDp() },
        sheetDragHandle = null,
        sheetSwipeEnabled = state.mode != HomeMode.PLACING,
    ) { padding ->
        // The map ends above the lowered sheet, so its attribution stays in view.
        Box(Modifier.fillMaxSize().padding(padding)) {
            map(if (state.mode == HomeMode.OTHERS) (sheetPx - peekPx).coerceAtLeast(0).toFloat() else 0f)
            if (state.mode == HomeMode.PLACING) Crosshair(Modifier.align(Alignment.Center))
            Column(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp)) {
                banner()
                Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MapButton(Icons.Filled.Add, R.string.add_title, links.onAdd)
                    MapButton(Icons.AutoMirrored.Filled.List, R.string.history_title, links.onHistory)
                    MapButton(Icons.Filled.Settings, R.string.settings_title, links.onSettings)
                }
            }
        }
    }
}

/** The share of the screen the list of other spots may take, so that the map stays in view above it. */
private const val OTHERS_SHARE = 0.4f

@Composable
private fun MapButton(icon: ImageVector, description: Int, onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick) { Icon(icon, contentDescription = stringResource(description)) }
}

/** A pin whose tip is the middle of the map. */
@Composable
internal fun Crosshair(modifier: Modifier = Modifier) {
    // The tip of the icon is at 22 of its 24 units.
    val tipBelowMiddle = CROSSHAIR_SIZE * (22f / 24f - 0.5f)
    Icon(
        Icons.Filled.Place,
        contentDescription = null,
        modifier.offset(y = -tipBelowMiddle).size(CROSSHAIR_SIZE),
        tint = MaterialTheme.colorScheme.primary,
    )
}

private val CROSSHAIR_SIZE = 48.dp

/** The sheet is up exactly while the other spots are listed, whether a button or the finger did it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetFollowsMode(scaffold: BottomSheetScaffoldState, mode: HomeMode, onMode: (HomeMode) -> Unit) {
    val sheet = scaffold.bottomSheetState
    val currentMode by rememberUpdatedState(mode)
    val currentOnMode by rememberUpdatedState(onMode)
    LaunchedEffect(sheet, mode) {
        if (mode == HomeMode.OTHERS) sheet.expand() else sheet.partialExpand()
    }
    LaunchedEffect(sheet) {
        // The first value is where it starts, not what a finger did.
        snapshotFlow { sheet.currentValue }.drop(1).collect { value ->
            if (value == SheetValue.Expanded && currentMode == HomeMode.ANSWER) currentOnMode(HomeMode.OTHERS)
            if (value == SheetValue.PartiallyExpanded && currentMode == HomeMode.OTHERS) currentOnMode(HomeMode.ANSWER)
        }
    }
}

@Composable
private fun SpotEditSnackbar(
    outcomes: Flow<SpotEdit>,
    snackbar: SnackbarHostState,
    onUndo: (SpotUndo) -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(outcomes, snackbar) {
        outcomes.collectLatest { edit ->
            val undo = edit.undo
            val message = context.getString(if (undo == null) R.string.map_edit_refused else R.string.home_corrected)
            val label = undo?.let { context.getString(R.string.map_edit_undo) }
            val result = snackbar.showSnackbar(message, label, duration = SnackbarDuration.Long)
            if (undo != null && result == SnackbarResult.ActionPerformed) onUndo(undo)
        }
    }
}
