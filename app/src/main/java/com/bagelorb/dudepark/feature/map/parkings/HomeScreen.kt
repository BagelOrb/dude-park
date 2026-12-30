package com.bagelorb.dudepark.feature.map.parkings

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.BottomSheetScaffoldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.isGuess
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.feature.map.GeoPoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop

/** Where the home screen leads. */
class HomeLinks(
    val onAdd: () -> Unit,
    /** To the trips of the tracked vehicle with this id, or to all when it is null, as for a guess. */
    val onHistory: (vehicleId: Long?) -> Unit,
    val onSettings: () -> Unit,
    /** Starts looking for where a drive or ride ends; null while the app does that already. */
    val onFind: (() -> Unit)?,
)

/**
 * The home screen: a map with what is parked and a sheet about one of them on it. Pulling the sheet up, or choosing one, shows all about
 * it, from [viewModelsOf] its parking, and its last trip on the map; in *Change location* the map has a [LocationChooser] and the detected
 * places on it. [toOpen] is the parking that a notification asks for, until it is [opened][onOpened]. [banner] is what must be said above
 * it all, such as that tracking is off; it gets whether the app knows of nothing yet, so that the sheet offers to start it.
 * [insteadOfNoParking] is what the sheet says then, if there is something better.
 */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    choosing: ChooserViewModels,
    links: HomeLinks,
    viewModelsOf: @Composable (ParkingSource) -> ParkingViewModels,
    toOpen: OpenParking?,
    onOpened: (OpenParking) -> Unit,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    insteadOfNoParking: (@Composable () -> Unit)? = null,
    banner: @Composable (isFirst: Boolean) -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val map = rememberSaveable(saver = ParkingMapState.Saver) { ParkingMapState() }
    ParkingEditSnackbar(viewModel.outcomes, snackbar, viewModel::undo)
    val shown = state.shown
    val viewModels = shown?.let { key(it.source) { viewModelsOf(it.source) } }
    val onAdd = {
        viewModel.setMode(HomeMode.ANSWER) // what is added is what Home is about then
        links.onAdd()
    }
    val onMode = { mode: HomeMode ->
        if (mode == HomeMode.CHANGE_LOCATION) choosing.search.clear()
        viewModel.setModeOn(map, mode)
    }
    val about = viewModels?.let { key(shown.source) { aboutOf(shown, it, onMode, viewModel) } }
    // Closing the details, or going to those of another, is the end of what was done in them.
    val onChoose = { answer: Parking ->
        val forget = { viewModels?.details?.forget() ?: Unit }
        if (state.mode == HomeMode.CHANGE_LOCATION) {
            viewModel.chooseInstead(answer, about?.state?.swap?.options.orEmpty(), onSwap = forget)
        } else {
            if (answer.source != shown?.source) forget()
            viewModel.choose(answer)
        }
    }
    ForgetsWhenClosed(viewModels?.details, isOpen = state.isAboutShown)
    LaunchedEffect(toOpen) {
        if (toOpen == null) return@LaunchedEffect
        if (shown?.source != ParkingSource.Pin(toOpen.pinId)) viewModels?.details?.forget()
        choosing.search.clear()
        map.goBack()
        viewModel.open(toOpen)
        onOpened(toOpen)
    }
    val onPick = { parking: Parking ->
        map.bringUnderPin(parking)
        viewModel.pick(parking)
    }
    val ring = RingOnMap(map, state.ring)
    val actions = HomeSheetActions(
        onChoose = onChoose,
        onMode = onMode,
        onItWasHere = viewModel::correctTo,
        onPick = onPick,
        onUnfold = { map.bringInView(state.others) },
        onSet = { viewModel.setLocation(ring.place()) },
        onAdd = onAdd,
        onFind = links.onFind,
    )
    // Not over the Undo of what made it a tracked one.
    if (state.asksToHideGuesses && snackbar.currentSnackbarData == null) HideGuessesDialog(viewModel::answerHideGuesses)
    HomeContent(
        state, actions, links, snackbar, about, modifier, insteadOfNoParking,
        banner = { if (state.current != null) banner(state.shown == null) },
    ) { coveredPx ->
        HomeMap(viewModel, state, actions, about, choosing, ring, coveredPx)
    }
}

/** The map of Home, of which [coveredPx] at the bottom are under the sheet. It has the [ring] while the location is changed. */
@Composable
private fun HomeMap(
    viewModel: HomeViewModel,
    state: HomeUiState,
    actions: HomeSheetActions,
    about: AboutParking?,
    choosing: ChooserViewModels,
    ring: RingOnMap,
    coveredPx: Float,
) {
    val map = ring.map
    val mine by choosing.myLocation.uiState.collectAsStateWithLifecycle()
    val shown = state.shown
    // Without any parking the map starts where the phone was, but doesn't follow it: the user may be looking around.
    var start by remember { mutableStateOf<GeoPoint?>(null) }
    val me = newestOf(state.latestLoc, mine.loc)
    if (start == null) start = me
    val isChanging = state.mode == HomeMode.CHANGE_LOCATION
    // A picked place is as accurate as it was detected.
    val shownRing = ring.takeIf { isChanging && state.picked == null }
    Box(Modifier.fillMaxSize()) {
        // The numbered places are what the map is about while the location is changed.
        val way = about?.state?.way.orEmpty().takeIf { !isChanging }.orEmpty()
        val isUnderWay = about?.state?.isUnderWay == true
        val onLetGo = { viewModel.pick(null) }
        val camera = if (isChanging) {
            val begin = ChooserBegin(shown?.place?.toGeoPoint() ?: start, isCloseUp = shown != null, ring.beginMeters)
            chooserCameraOf(begin, state.picked, map, choosing, onLetGo)
        } else {
            cameraOf(state, start, way, isUnderWay)
        }
        // The camera of a trip that grows with each loc is still about the same.
        val follows = shown?.source?.takeIf { isUnderWay && !isChanging }?.let { it to state.mode }
        ParkingMap(
            markersOf(state), me, camera, Modifier.fillMaxSize().dragsRing(shownRing), map, coveredPx, way, follows,
            cameraWithoutStreetsOf(state, me, isUnderWay),
        ) { marker ->
            val parking = parkingOf(marker, state) ?: return@ParkingMap
            if (marker is PinMarker.Numbered) actions.onPick(parking) else actions.onChoose(parking)
        }
        if (isChanging) {
            LocationChooser(map, shownRing, shown?.look(state.looks), choosing, onLetGo)
        } else {
            val aboveSheet = Modifier.align(Alignment.BottomEnd).padding(bottom = with(LocalDensity.current) { coveredPx.toDp() })
            MyLocationButton(choosing.myLocation, map, aboveSheet.padding(8.dp), about = Triple(state.mode, shown?.source, shown?.place))
        }
    }
}

/** All about [parking]. What is taken away or changed there is [home]'s to do, as that may be about another parking afterwards. */
@Composable
private fun aboutOf(parking: Parking, viewModels: ParkingViewModels, onMode: (HomeMode) -> Unit, home: HomeViewModel): AboutParking {
    val state by viewModels.parking.uiState.collectAsStateWithLifecycle()
    val details by viewModels.details.uiState.collectAsStateWithLifecycle()
    // Undoing a move or a swap is in the snackbar.
    val detailsEdits = DetailsEdits(
        onMove = { onMode(HomeMode.CHANGE_LOCATION) },
        onUndoMove = {},
        viewModels.details::setNote, viewModels.details::removePhoto, rememberPicturePicker(viewModels.details::usePhoto),
    )
    val edits = ParkingEdits(
        SwapEdits(home::swap, onUndo = {}), detailsEdits, viewModels.vehicle?.let { vehicleEditsOf(it) },
        changesWhatLeft = true, onRemoveVehicle = home::remove,
    )
    return AboutParking(state, details, edits)
}

private fun parkingOf(marker: PinMarker, state: HomeUiState): Parking? = when (marker) {
    is PinMarker.Numbered -> state.others?.getOrNull(marker.number - 1)
    is PinMarker.Pin -> state.current?.parkings.orEmpty().firstOrNull { it.place.toGeoPoint() == marker.position }
}

/** The home screen around its [map], which gets how many pixels of it the sheet covers; [about] tells all about the shown parking. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeContent(
    state: HomeUiState,
    actions: HomeSheetActions,
    links: HomeLinks,
    snackbar: SnackbarHostState,
    about: AboutParking?,
    modifier: Modifier = Modifier,
    insteadOfNoParking: (@Composable () -> Unit)? = null,
    banner: @Composable () -> Unit = {},
    map: @Composable (coveredPx: Float) -> Unit,
) {
    val density = LocalDensity.current
    var peekPx by remember { mutableIntStateOf(0) }
    var belowPx by remember { mutableIntStateOf(0) }
    val screenPx = LocalWindowInfo.current.containerSize.height
    val scaffold = rememberBottomSheetScaffoldState(snackbarHostState = snackbar)
    val parking = state.shown
    val isChanging = state.mode == HomeMode.CHANGE_LOCATION
    val canSwipe = !isChanging && parking != null
    SheetFollowsMode(scaffold, state.mode, canRaise = parking != null, actions.onMode)
    LeavingMode(state.mode, state.back, actions.onMode)
    val editor = key(parking?.source) { rememberOpenEditor(isShown = state.mode == HomeMode.DETAILS) }
    val onIcon = { editor.toggle(ParkingEditor.VEHICLE) }
    // The answer is for finding it: what can be changed is all in the raised sheet.
    val isVehicleOpen = editor.current == ParkingEditor.VEHICLE
    val vehicle = vehicleButtonsOf(parking.takeIf { state.mode == HomeMode.DETAILS }, about?.edits, isVehicleOpen, onIcon, links.onHistory)
    val corrections = about?.corrections(editor)?.takeIf { state.mode == HomeMode.DETAILS }
    BottomSheetScaffold(
        sheetContent = {
            Column(Modifier.onSizeChanged { peekPx = it.height }, horizontalAlignment = Alignment.CenterHorizontally) {
                // Only where there is something to pull up.
                if (canSwipe) BottomSheetDefaults.DragHandle() else Spacer(Modifier.height(16.dp))
                val ofAnswer = Modifier.padding(bottom = 8.dp).clearOfNavigationBar(!state.mode.isRaised)
                HomeAnswer(state, actions, vehicle, corrections, ofAnswer, insteadOfNoParking)
            }
            if (!isChanging && parking != null && about != null) {
                val height = with(density) { (screenPx * BELOW_SHARE).toDp() }
                // Above the keyboard, which is no reason for the map to move.
                val below = Modifier.imePadding().onSizeChanged { belowPx = it.height }.heightIn(max = height)
                key(parking.source) { SheetDetails(about, parking, editor, below) }
            }
        },
        modifier = modifier,
        scaffoldState = scaffold,
        // It is above the lowered sheet, but at the edge of the screen while that is up.
        snackbarHost = { SnackbarHost(it, if (state.mode.isRaised) Modifier.navigationBarsPadding() else Modifier) },
        sheetPeekHeight = with(density) { peekPx.toDp() },
        sheetDragHandle = null,
        sheetSwipeEnabled = canSwipe,
    ) { padding ->
        // The map ends above the lowered sheet, so its attribution stays in view.
        Box(Modifier.fillMaxSize().padding(padding)) {
            OnceMeasured(peekPx) { map(if (state.mode.isRaised) belowPx.toFloat() else 0f) }
            // The address bar is there while the location is changed, and nothing leads away then but what that is about.
            if (isChanging) return@Box
            Column(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp)) {
                banner()
                Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Else it is in the details, but without a vehicle there are none.
                    if (state.current != null && parking == null) {
                        FilledTonalIconButton(onClick = { links.onHistory(null) }) {
                            Icon(painterResource(R.drawable.ic_history), contentDescription = stringResource(R.string.history_title))
                        }
                    }
                    FilledTonalIconButton(onClick = links.onSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings_title))
                    }
                }
            }
        }
    }
}

/** What the raised sheet has below the answer. */
@Composable
private fun SheetDetails(about: AboutParking, parking: Parking, editor: OpenEditor, modifier: Modifier) {
    val scroll = rememberScrollState()
    // An editor opens at the top, right below its button.
    LaunchedEffect(editor.current) { if (editor.current != null) scroll.scrollTo(0) }
    Column(modifier.verticalScroll(scroll).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
        ParkingAbout(about, parking, editor, tripOnMap = null)
    }
}

/** Only the vehicle at a pin can be edited, and only a tracked one removed: a guess is none. */
private fun vehicleButtonsOf(
    parking: Parking?,
    edits: ParkingEdits?,
    isEditorOpen: Boolean,
    onIcon: () -> Unit,
    onHistory: (Long?) -> Unit,
) = VehicleButtons(
    isEditorOpen,
    onToggleEditor = onIcon.takeIf { parking != null && edits?.vehicleAt(parking) != null },
    onRemove = edits?.onRemoveVehicle?.takeIf { parking?.vehicle?.isTracked == true },
    onHistory = parking?.let { { onHistory(it.vehicle?.takeUnless { vehicle -> vehicle.isGuess }?.id) } },
)

/** The room for the navigation bar goes under what is lowest in the sheet: the answer is that only while the sheet is down. */
private fun Modifier.clearOfNavigationBar(isLowest: Boolean): Modifier = if (isLowest) navigationBarsPadding() else this

/** Whether the sheet is up. */
private val HomeMode.isRaised: Boolean get() = this == HomeMode.DETAILS

@Composable
private fun ForgetsWhenClosed(details: DetailsViewModel?, isOpen: Boolean) {
    LaunchedEffect(details, isOpen) { if (!isOpen) details?.forget() }
}

/**
 * Back goes up one level, and closing the details ends typing in them: they are below the screen then, and the keyboard would cover the
 * answer.
 */
@Composable
private fun LeavingMode(mode: HomeMode, back: HomeMode, onMode: (HomeMode) -> Unit) {
    val focus = LocalFocusManager.current
    LaunchedEffect(mode) { if (mode != HomeMode.DETAILS) focus.clearFocus() }
    BackHandler(enabled = mode != HomeMode.ANSWER) { onMode(if (mode == HomeMode.CHANGE_LOCATION) back else HomeMode.ANSWER) }
}

/** The share of the screen that what is below the answer may take, so that the map stays in view above it. */
internal const val BELOW_SHARE = 0.4f

/** The sheet is up exactly while the details are shown, whether a button or the finger did it; without a parking there are none. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetFollowsMode(scaffold: BottomSheetScaffoldState, mode: HomeMode, canRaise: Boolean, onMode: (HomeMode) -> Unit) {
    val sheet = scaffold.bottomSheetState
    val currentMode by rememberUpdatedState(mode)
    val currentCanRaise by rememberUpdatedState(canRaise)
    val currentOnMode by rememberUpdatedState(onMode)
    LaunchedEffect(sheet, mode) {
        if (mode.isRaised) sheet.expand() else sheet.partialExpand()
    }
    LaunchedEffect(sheet) {
        // The first value is where it starts, not what a finger did.
        snapshotFlow { sheet.currentValue }.drop(1).collect { value ->
            val isPulledUp = value == SheetValue.Expanded && currentMode == HomeMode.ANSWER
            if (isPulledUp && currentCanRaise) currentOnMode(HomeMode.DETAILS)
            if (value == SheetValue.PartiallyExpanded && currentMode.isRaised) currentOnMode(HomeMode.ANSWER)
        }
    }
}

@Composable
internal fun ParkingEditSnackbar(
    outcomes: Flow<ParkingEdit>,
    snackbar: SnackbarHostState,
    onUndo: (ParkingEdit) -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(outcomes, snackbar) {
        outcomes.collectLatest { edit ->
            val undo = edit.undo
            val message = context.outcomeText(edit)
            val label = undo?.let { context.getString(R.string.map_edit_undo) }
            val result = snackbar.showSnackbar(message, label, duration = SnackbarDuration.Long)
            if (undo != null && result == SnackbarResult.ActionPerformed) onUndo(edit)
        }
    }
}

/** What the [edit] did, or that it did nothing. */
internal fun Context.outcomeText(edit: ParkingEdit): String {
    val undo = edit.undo ?: return getString(R.string.map_edit_refused)
    return when (edit.kind) {
        ParkingEdit.Kind.PLACED -> getString(R.string.home_corrected)
        ParkingEdit.Kind.SWAPPED -> getString(R.string.home_swapped)
        ParkingEdit.Kind.ASSIGNED -> getString(R.string.history_assigned)
        ParkingEdit.Kind.REMOVED -> undo.removed.let { getString(R.string.home_removed, nameText(it, it?.transport)) }
    }
}

/**
 * Shows the [map] once the height of the lowered sheet, [peekPx], is known. Before that it would get the height of the whole screen, and
 * be resized while it draws its first frames.
 */
@Composable
private fun OnceMeasured(peekPx: Int, map: @Composable () -> Unit) {
    if (peekPx > 0) map()
}
