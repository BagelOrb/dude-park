package com.bagelorb.dudepark.feature.map.parkings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.location.PlaceAnswer
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.core.ui.dashedCircle
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.GeoPoint
import com.bagelorb.dudepark.feature.map.maplibre.ParkPinLayer
import kotlin.math.cos

/** What brings the map of a [LocationChooser] somewhere else. */
class ChooserViewModels(val myLocation: MyLocationViewModel, val search: PlaceSearchViewModel)

/**
 * Where a [LocationChooser] begins: close up, or with the surroundings. Without a [point] that is wherever the phone turns
 * out to be. Close up is still at least [minMeters] wide.
 */
internal data class ChooserBegin(val point: GeoPoint?, val isCloseUp: Boolean, val minMeters: Double)

/**
 * What lies over a [map] on which one points out where a vehicle is, wherever in the app that is: the pin in its middle, with the [look] of
 * that vehicle if it has one yet, the [ring] of how accurate that is, the search for an address or place and the button to where the phone
 * is. A picked place has no ring, as it is as accurate as it was detected. [chooserCameraOf] is the camera that goes with it. Whatever
 * moves the map calls [onLetGo]: the detected place that was picked is no longer under the pin then.
 */
@Composable
internal fun LocationChooser(
    map: ParkingMapState,
    ring: RingOnMap?,
    look: PinLook?,
    viewModels: ChooserViewModels,
    onLetGo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (myLocation, search) = viewModels.myLocation to viewModels.search
    val currentOnLetGo by rememberUpdatedState(onLetGo)
    val mine by myLocation.uiState.collectAsStateWithLifecycle()
    // What was asked for last is where the map goes.
    LaunchedEffect(mine.isSearching) { if (mine.isSearching) search.stop() }
    DisposableEffect(map) {
        val letGo = { currentOnLetGo() }
        map.panListeners += letGo
        onDispose {
            map.panListeners -= letGo
            map.bringInView(emptyList<GeoPoint>()) // the places are no longer on it
        }
    }
    Box(modifier.fillMaxSize()) {
        ring?.let { AccuracyRing(it) }
        val middle = Modifier.align(Alignment.Center)
        if (look != null) MiddlePin(look, middle) else Crosshair(middle)
        MyLocationButton(myLocation, map, Modifier.align(Alignment.BottomEnd).padding(8.dp), keepsZoom = true, onLocate = onLetGo)
        // The end stays free for the compass.
        val top = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp).padding(end = 48.dp)
        PlaceSearchField(search, map, myLocation::stop, top)
    }
}

/** Puts the detected place [parking] under the pin. That lets go of the one before, so the caller picks this one afterwards. */
internal fun ParkingMapState.bringUnderPin(parking: Parking) {
    onPan() // a search for something else would take the map away again
    centreOn(parking.place.toGeoPoint())
}

/** Zooms out until the detected [places] are in view, while the same point stays under the pin. */
internal fun ParkingMapState.bringInView(places: List<Parking>?) = bringInView(places.orEmpty().map { it.place.toGeoPoint() })

/** The camera of the [map] under a [LocationChooser], while [picked] is the detected place under its pin. */
@Composable
internal fun chooserCameraOf(
    begin: ChooserBegin,
    picked: Parking?,
    map: ParkingMapState,
    viewModels: ChooserViewModels,
    onLetGo: () -> Unit,
): CameraTarget? {
    val mine by viewModels.myLocation.uiState.collectAsStateWithLifecycle()
    val searching by viewModels.search.uiState.collectAsStateWithLifecycle()
    val asks = ChooserAsks(picked?.place?.toGeoPoint(), newestOf(mine.loc), searching.answer as? PlaceAnswer.Found)
    return chooserCameraOf(begin, asks, map, viewModels.search.mapMeters) {
        onLetGo()
        viewModels.search.onAnswered()
    }
}

/** Where the user asked the map to go: a [picked] place, where the phone was [located] or a place that was [sought]. */
internal data class ChooserAsks(val picked: GeoPoint? = null, val located: GeoPoint? = null, val sought: PlaceAnswer.Found? = null)

/**
 * Follows where [begin] is as long as the user hasn't moved the map or asked for something; turning the screen keeps the map where it
 * is. What was located or picked goes under the pin by itself, so here that only sets where a map without a start begins. What was sought
 * is a new start, after which [onSought] is called. The surroundings are [meters] wide.
 */
@Composable
internal fun chooserCameraOf(
    begin: ChooserBegin,
    asks: ChooserAsks,
    map: ParkingMapState,
    meters: Int,
    onSought: () -> Unit,
): CameraTarget? {
    var start by remember { mutableStateOf(map.before ?: begin.point) }
    var isCloseUp by rememberSaveable { mutableStateOf(begin.isCloseUp) }
    var isTheUsers by rememberSaveable { mutableStateOf(false) }
    DisposableEffect(map) {
        // A map without a start shows no surroundings yet, so dragging that doesn't keep the first loc away.
        val onPan = { if (start != null) isTheUsers = true }
        map.panListeners += onPan
        onDispose { map.panListeners -= onPan }
    }
    LaunchedEffect(asks.sought) {
        val sought = asks.sought ?: return@LaunchedEffect
        val point = sought.place.toGeoPoint()
        start = point
        isCloseUp = sought.isExact
        isTheUsers = true
        map.goTo(point)
        onSought()
    }
    LaunchedEffect(begin.point, asks.located, asks.picked) {
        val asked = asks.picked ?: asks.located
        if (asked != null) {
            if (start == null) start = asked
            isTheUsers = true
        }
        if (begin.point != null && !isTheUsers) start = begin.point
    }
    return start?.let { if (isCloseUp) CameraTarget.Single(it, begin.minMeters) else around(it, meters.toDouble()) }
}

/** The square with [me] in the middle and sides of [meters]. */
internal fun around(me: GeoPoint, meters: Double): CameraTarget.Fit {
    val latitudes = meters / 2 / METERS_PER_DEGREE
    val longitudes = latitudes / cos(Math.toRadians(me.latitude))
    return CameraTarget.Fit(me.latitude - latitudes, me.longitude - longitudes, me.latitude + latitudes, me.longitude + longitudes)
}

private const val METERS_PER_DEGREE = 111_195.0

/** The pin as it will be on the map, with its tip in the middle. What is set there is no guess any more. */
@Composable
private fun MiddlePin(look: PinLook, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val image = remember(context, look) { ParkPinLayer.image(context, look.copy(isGuess = false)).asImageBitmap() }
    Image(image, contentDescription = null, modifier.offset { IntOffset(0, -image.height / 2) })
}

/** A pin whose tip is the middle of the map, for a vehicle that isn't known yet. */
@Composable
private fun Crosshair(modifier: Modifier = Modifier) {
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

/**
 * A row that unfolds the detected [places], numbered as on the map; null while they are looked for. [onUnfold] is called when their
 * list comes into view, for the map to show them too, but not again when they were looked for anew meanwhile.
 */
@Composable
internal fun DetectedPlaces(places: List<Parking>?, picked: Parking?, onUnfold: () -> Unit, onPick: (Parking) -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val hasPlaces = !places.isNullOrEmpty()
    Row(
        Modifier.fillMaxWidth().clickable(enabled = hasPlaces) { isOpen = !isOpen }.heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.detected_places), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        val count = when {
            places == null -> stringResource(R.string.detected_searching)
            places.isEmpty() -> stringResource(R.string.detected_none)
            else -> places.size.toString()
        }
        Text(count, style = MaterialTheme.typography.bodyLarge)
        if (hasPlaces) {
            Icon(
                if (isOpen) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                stringResource(if (isOpen) R.string.detected_hide else R.string.detected_show),
            )
        }
    }
    TellsOfUnfolding(isOpen, hasPlaces, onUnfold)
    if (!isOpen || !hasPlaces) return
    BackHandler { isOpen = false }
    // Only so high that the map stays in view above it.
    val height = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height * BELOW_SHARE).toDp() }
    Column(Modifier.heightIn(max = height).verticalScroll(rememberScrollState())) {
        places.orEmpty().forEachIndexed { index, parking ->
            NumberedParking(index + 1, parking, onClick = { onPick(parking) }, isChosen = parking.source == picked?.source)
        }
    }
}

/** Calls [onUnfold] once each time the list [is open][isOpen], as soon as it [has places][hasPlaces]. */
@Composable
private fun TellsOfUnfolding(isOpen: Boolean, hasPlaces: Boolean, onUnfold: () -> Unit) {
    val currentOnUnfold by rememberUpdatedState(onUnfold)
    var isTold by remember { mutableStateOf(false) }
    LaunchedEffect(isOpen, hasPlaces) {
        if (isOpen && hasPlaces && !isTold) currentOnUnfold()
        isTold = isOpen && (isTold || hasPlaces)
    }
}

/** The circle grows with the size of the text. */
@Composable
private fun NumberInCircle(number: Int) {
    val style = MaterialTheme.typography.bodyLarge
    val size = with(LocalDensity.current) { style.fontSize.toDp() } * CIRCLE_PER_TEXT
    Box(Modifier.size(size).dashedCircle(LocalContentColor.current), contentAlignment = Alignment.Center) {
        Text(number.toString(), style = style)
    }
}

/** Room for two digits: 28 dp around text of the usual size. */
private const val CIRCLE_PER_TEXT = 1.75f

/** A detected place, with its [number] on the map. */
@Composable
private fun NumberedParking(number: Int, parking: Parking, onClick: () -> Unit, isChosen: Boolean) {
    // The surface gives its text the colour that is readable on it.
    Surface(color = if (isChosen) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent) {
        Row(
            Modifier.fillMaxWidth().selectable(isChosen, onClick = onClick).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NumberInCircle(number)
            Column(Modifier.weight(1f)) {
                Text(momentText(parking.timeMillis), style = MaterialTheme.typography.bodyLarge)
                val about = listOfNotNull(nameText(parking), stayText(parking)).joinToString(" · ")
                Text(about, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
