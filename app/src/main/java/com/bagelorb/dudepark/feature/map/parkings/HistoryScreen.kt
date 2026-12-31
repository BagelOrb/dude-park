package com.bagelorb.dudepark.feature.map.parkings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.ui.ActivityColors
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.domain.history.HistoryEntry
import com.bagelorb.dudepark.domain.history.OfVehicle
import com.bagelorb.dudepark.domain.pins.standsAt
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.cameraFor
import kotlinx.coroutines.launch

/** What one does in the history; a trip is known by the key of its item. */
class HistoryActions(
    val onShow: (OfVehicle) -> Unit,
    val onToggle: (ActivityClass) -> Unit,
    /** Selects one, or none when it was selected already. */
    val onSelect: (String) -> Unit,
    val onAssign: (Vehicle?) -> Unit,
    /** To the page of the parking with this pin. */
    val onParking: (Long) -> Unit,
)

/** The trips on a map, and below it the list to scroll through them, to look at one and to say which vehicle it was with. */
@Composable
fun HistoryScreen(viewModel: HistoryViewModel, snackbar: SnackbarHostState, onParking: (Long) -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val map = rememberSaveable(saver = ParkingMapState.Saver) { ParkingMapState() }
    val list = rememberLazyListState()
    val shown = rememberShownEntries(state, list, viewModel::onSeen)
    ParkingEditSnackbar(viewModel.outcomes, snackbar, viewModel::undo)
    val selected = state.selected
    val overview = overviewOf(shown.settled)
    val onSelect = { key: String ->
        // Unselecting leads back to where the user had the map.
        if (selected == null) map.keepPlaceFor(overview)
        viewModel.select(key.takeIf { it != selected?.item?.key })
    }
    BackHandler(enabled = selected != null) { viewModel.select(null) }
    val actions = HistoryActions(viewModel::show, viewModel::toggle, onSelect, viewModel::assign, onParking)
    HistoryContent(state, list, actions, modifier) {
        // The selected one is there wherever the list is, and on top.
        val drawn = (shown.now - setOfNotNull(selected)).asReversed() + listOfNotNull(selected)
        val pins = drawn.filter { it.item.trip != null }
        val markers = pins.map { markerOf(it, state) }
        ParkingMap(
            markers, me = null, camera = selected?.let { cameraOf(it) } ?: overview, Modifier.fillMaxSize(), map,
            // A map that the user has moved stays there while more of them are found, and while the list goes by a selected one.
            follows = Triple(state.filter.of, state.filter.also, selected?.item?.key ?: shown.first),
            trips = drawn.map { lineOf(it, state) },
            onTrip = { index -> drawn.getOrNull(index)?.let { onSelect(it.item.key) } },
        ) { marker -> pins.getOrNull(markers.indexOf(marker))?.let { onSelect(it.item.key) } }
    }
}

/** The entries that are on the map [now], and those that it looks at, from the one at [first] on: these follow when the list is at rest. */
private class ShownEntries(val now: List<HistoryEntry>, val settled: List<HistoryEntry>, val first: Int)

@Composable
private fun rememberShownEntries(state: HistoryUiState, list: LazyListState, onSeen: (Int) -> Unit): ShownEntries {
    var first by rememberSaveable { mutableIntStateOf(0) }
    var settled by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(list) {
        // Only a finger takes the map along: when the list goes to a trip that was chosen on the map, that stays what it was.
        var isByFinger = false
        launch { list.interactionSource.interactions.collect { if (it is DragInteraction.Start) isByFinger = true } }
        snapshotFlow { list.firstVisibleItemIndex to list.isScrollInProgress }.collect { (index, isMoving) ->
            if (!isByFinger) return@collect
            first = index
            if (!isMoving) {
                settled = index
                isByFinger = false
            }
        }
    }
    LookUpMore(list, onSeen)
    var shownFilter by remember { mutableStateOf(state.filter.of to state.filter.also) }
    LaunchedEffect(state.filter.of, state.filter.also) {
        // Not on coming back from another screen, which leaves the list where it was.
        if (shownFilter == state.filter.of to state.filter.also) return@LaunchedEffect
        shownFilter = state.filter.of to state.filter.also
        list.scrollToItem(0)
        first = 0
        settled = 0
    }
    LaunchedEffect(state.entries.isEmpty()) {
        // The list can't keep its place without them, as when the app was started anew.
        if (state.entries.isEmpty()) {
            first = 0
            settled = 0
        }
    }
    BringIntoView(state, list)
    return ShownEntries(onMapFrom(state.entries, first, state.onMap), onMapFrom(state.entries, settled, state.onMap), settled)
}

/** Tells how far the [list] has been seen, for more to be there before its end. */
@Composable
internal fun LookUpMore(list: LazyListState, onSeen: (Int) -> Unit) {
    val currentOnSeen by rememberUpdatedState(onSeen)
    LaunchedEffect(list) {
        // Only what is scrolled to, or what a list has that is too short to be scrolled.
        snapshotFlow { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.takeIf { list.canScrollBackward || !list.canScrollForward } }
            .collect { index -> index?.let(currentOnSeen) }
    }
}

/** One that was chosen on the map can be out of view in the list, and what unfolds below a row can be too. */
@Composable
private fun BringIntoView(state: HistoryUiState, list: LazyListState) {
    val currentEntries by rememberUpdatedState(state.entries)
    LaunchedEffect(state.selected?.item?.key) {
        val index = currentEntries.indexOfFirst { it.item.key == state.filter.kept }
        if (index < 0) return@LaunchedEffect
        withFrameNanos {} // it has unfolded by the next one
        withFrameNanos {}
        val layout = list.layoutInfo
        val row = layout.visibleItemsInfo.firstOrNull { it.index == index }
        val below = row?.let { it.offset + it.size - layout.viewportEndOffset } ?: 0
        if (row == null || row.offset < 0) {
            list.animateScrollToItem(index)
        } else if (below > 0) {
            list.animateScrollBy(below.toFloat())
        }
    }
}

/** The [count] of the [entries] from the [first] that is in view on, or the last ones when there are no more. */
internal fun onMapFrom(entries: List<HistoryEntry>, first: Int, count: Int): List<HistoryEntry> =
    entries.drop(minOf(first, entries.size - count).coerceAtLeast(0)).take(count)

private fun overviewOf(entries: List<HistoryEntry>): CameraTarget? =
    entries.flatMap { it.item.way }.takeIf { it.isNotEmpty() }?.let { way -> cameraFor(way.map { it.toGeoPoint() }) }

private fun cameraOf(entry: HistoryEntry): CameraTarget =
    cameraFor(entry.item.way.map { it.toGeoPoint() } + listOfNotNull(entry.pin?.standsAt?.toGeoPoint()))

/** How what the trip was with looks; null for walking and standing still. */
internal fun HistoryEntry.look(looks: Map<Transport, PinLook>): PinLook? = item.trip?.let { looks[it.transport] }?.of(vehicle)

private fun markerOf(entry: HistoryEntry, state: HistoryUiState): PinMarker.Pin {
    val place = entry.pin?.standsAt ?: checkNotNull(entry.item.trip).end
    val isFaded = state.selected.let { it != null && it.item.key != entry.item.key }
    return PinMarker.Pin(place.toGeoPoint(), accuracyMeters = null, checkNotNull(entry.look(state.looks)), isFaded)
}

internal fun lineOf(entry: HistoryEntry, state: HistoryUiState): TripLine {
    val emphasis = when (state.selected?.item?.key) {
        null -> TripLine.Emphasis.NORMAL
        entry.item.key -> TripLine.Emphasis.SELECTED
        else -> TripLine.Emphasis.FADED
    }
    val color = entry.look(state.looks)?.color?.argb ?: ActivityColors.fill(entry.item.activityClass, dark = false)
    return TripLine(entry.item.way.map { it.toGeoPoint() }, color, emphasis)
}

/** The [map] of the trips above the card that lists them. */
@Composable
internal fun HistoryContent(
    state: HistoryUiState,
    list: LazyListState,
    actions: HistoryActions,
    modifier: Modifier = Modifier,
    map: @Composable () -> Unit,
) {
    Column(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().weight(1f)) { map() }
        HistoryCard(state, list, actions, Modifier.fillMaxWidth().weight(1f))
    }
}
