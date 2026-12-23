package com.bagelorb.dudepark.feature.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.core.labels.LabelActions
import com.bagelorb.dudepark.core.labels.LabelEditing
import com.bagelorb.dudepark.core.labels.SelectionActions
import com.bagelorb.dudepark.core.labels.selectionActions
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.selection.MapRequest
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionStore
import com.bagelorb.dudepark.core.settings.SettingKey
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.settings.set
import com.bagelorb.dudepark.core.settings.timeFilterOf
import com.bagelorb.dudepark.core.settings.toSettingValues
import com.bagelorb.dudepark.core.track.TrackAnalysis
import com.bagelorb.dudepark.core.track.TrackView
import com.bagelorb.dudepark.core.track.withTrackData
import com.bagelorb.dudepark.domain.detection.DetectionSettings
import com.bagelorb.dudepark.domain.labels.Agreement
import com.bagelorb.dudepark.domain.labels.Stretch
import com.bagelorb.dudepark.domain.labels.disagreements
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/** The filters of explore mode: the `map.*` settings, plus the detection settings the Filters sheet edits. */
data class MapFilters(
    /** The part of the log to show; the time window is applied before merging. */
    val time: TimeFilter,
    /** Merge periods of standing still into one point (`mergeStationaryPeriods`). */
    val mergeStationary: Boolean,
    /** Don't show locs with no accuracy or one worse than [accuracyLimitMeters]; merging still sees them as evidence. */
    val hideInaccurate: Boolean,
    /** The worst accuracy in metres that is still shown while [hideInaccurate] is on. */
    val accuracyLimitMeters: Int,
    /** The significance level α of the statistical tests of merging, in percent. */
    val significancePercent: Double,
    /** Whether the legend on the map is expanded (it is a small chip when not). */
    val showLegend: Boolean,
)

/** The filters the [settings] describe. */
fun mapFiltersOf(settings: Settings) = MapFilters(
    time = timeFilterOf(settings),
    mergeStationary = settings[SettingKeys.MAP_MERGE_STATIONARY],
    hideInaccurate = settings[SettingKeys.MAP_HIDE_INACCURATE],
    accuracyLimitMeters = settings[SettingKeys.ACCURACY_LIMIT_METERS],
    significancePercent = settings[SettingKeys.SIGNIFICANCE_PERCENT],
    showLegend = settings[SettingKeys.MAP_SHOW_LEGEND],
)

/** Which layers of the map are drawn (the `map.show*` settings): every one unless [shown] says otherwise. */
data class MapLayers(val shown: Set<MapLayer> = MapLayer.entries.toSet()) {
    operator fun contains(layer: MapLayer): Boolean = layer in shown

    /** The segment ticks mark the detected track, so they go when the detection layer does. */
    val ticks: Boolean get() = MapLayer.SEGMENTS in shown && MapLayer.DETECTION in shown
}

enum class MapLayer(val key: SettingKey<Boolean>) {
    LABELS(SettingKeys.MAP_SHOW_LABELS),
    DETECTION(SettingKeys.MAP_SHOW_DETECTION),
    DISAGREEMENT(SettingKeys.MAP_SHOW_DISAGREEMENT),
    PARKING(SettingKeys.MAP_SHOW_PARKING),
    SEGMENTS(SettingKeys.MAP_SHOW_SEGMENTS),
}

fun mapLayersOf(settings: Settings) = MapLayers(MapLayer.entries.filter { settings[it.key] }.toSet())

/** What the controls hold that is not a setting: the selection and playhead the tabs share, playback and the camera follow. */
data class MapControls(
    val selection: Selection? = null,
    /** Null until the playhead has been moved: it is then at the end of the track. */
    val playheadMillis: Long? = null,
    val playing: Boolean = false,
    val speed: PlaybackSpeed = PlaybackSpeed.MINUTE,
    /** Whether the camera follows the newest loc while tracking; a pan turns it off. */
    val following: Boolean = true,
    /** A move the camera is asked to make, until it has been handled. */
    val request: MapRequest? = null,
)

/** What the previous and next buttons jump between. */
enum class NavTarget { STOP, DISAGREEMENT, LABEL }

/**
 * [features] is null until the location log has been read the first time. They belong to [filters]`.time`: a state never pairs a
 * new time filter with the features of the previous one. [logIsEmpty] tells an empty log from a range without locs.
 */
data class MapUiState(
    val features: MapFeatures? = null,
    /** The time range and log [features] are of; null with them. */
    val window: MapWindowKey? = null,
    val filters: MapFilters,
    val logIsEmpty: Boolean = false,
    val settings: Settings? = null,
    val layers: MapLayers = MapLayers(),
    /** The labels and parking marks of the time window. */
    val labels: List<Label> = emptyList(),
    val parkingMarks: List<ParkingMark> = emptyList(),
    /** The labelled stretches where detection says another class. */
    val disagreements: List<Stretch> = emptyList(),
    val agreement: AgreementCardValues? = null,
    val detection: DetectionSettings? = null,
    /** The window's recorded locs and estimates, for the loc inspector. */
    val locs: List<Loc> = emptyList(),
    val estimates: List<ActivityEstimate> = emptyList(),
    val readOnly: Boolean = false,
    val tracking: Boolean = false,
    /** The newest recorded loc, for *Follow live*. */
    val newestLoc: GeoPoint? = null,
)

/**
 * The analysed track of the viewed log, inside the chosen time range, from [analysis] as map features; follows the log, so new locs
 * appear while the map is open. The filters are settings (`map.*`, `detection.*`), so they survive a restart and follow a change made
 * in the Settings screen. The selection and playhead are the ones the tabs share; playback and the camera follow are the Map's own.
 */
@Suppress("TooManyFunctions") // one method per action of the Map screen
class MapViewModel(
    private val analysis: TrackAnalysis,
    private val settings: SettingsAccess,
    private val selections: SelectionStore,
    actions: LabelActions,
    readOnly: Flow<Boolean>,
    isTracking: StateFlow<Boolean>,
    private val clock: Clock,
    compute: CoroutineDispatcher,
) : ViewModel() {
    private val computed: Flow<MapUiState> = analysis.view
        .filterNotNull()
        // Once per track: a label or layer change rebuilds no features.
        .withTrackData { track ->
            val context = currentCoroutineContext()
            buildMapFeatures(track) { context.ensureActive() }
        }
        .map { (view, features) -> mapUiState(view, features) }
        .flowOn(compute)

    val uiState: StateFlow<MapUiState> = computed
        .scan(null as MapUiState?, ::withPreviousAgreement)
        .filterNotNull()
        .combine(combine(readOnly, isTracking, ::Pair)) { state, (viewOnly, tracking) ->
            state.copy(readOnly = viewOnly, tracking = tracking)
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            MapUiState(
                filters = mapFiltersOf(settings.settings.value),
                settings = settings.settings.value,
                layers = mapLayersOf(settings.settings.value),
            ),
        )

    private data class Playback(
        val playing: Boolean = false,
        val speed: PlaybackSpeed = PlaybackSpeed.MINUTE,
        val following: Boolean = true,
    )

    private val playback = MutableStateFlow(Playback())

    /** The overlays that are on. Not part of [uiState]: a switch must work, and the pins must show, while a long analysis runs. */
    val overlays: StateFlow<ShownOverlays> = combine(settings.settings, analysis.parkPins, ::shownOverlaysOf).stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        shownOverlaysOf(settings.settings.value, emptyList()),
    )

    /** Without the raw data nothing is selected, played or marked by the playhead here; the Timeline keeps its selection. */
    val controls: StateFlow<MapControls> = combine(
        selections.selection, selections.playhead, playback, selections.mapRequest, settings.settings.map(::showsRawData), ::controlsOf,
    ).stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        controlsOf(
            selections.selection.value, selections.playhead.value, playback.value, selections.mapRequest.value,
            showsRawData(settings.settings.value),
        ),
    )

    /** Decides the camera moves. Here, so that what was fitted and where the camera was survive the map. Main thread only. */
    val camera = MapCamera()

    /**
     * Whether [state]'s features are those of the log and time range chosen now. After one changed on another tab they lag behind, and
     * a camera move made then would be undone by the fit of the new ones.
     */
    fun showsCurrentRange(state: MapUiState): Boolean =
        state.window == MapWindowKey(timeFilterOf(settings.settings.value), analysis.currentLog)

    /** What [camera] decides from. */
    fun cameraInput(state: MapUiState, controls: MapControls): CameraInput {
        val points = state.features?.points.orEmpty()
        return CameraInput(
            window = state.window,
            windowIsCurrent = showsCurrentRange(state),
            overview = state.features?.camera ?: CameraTarget.Default,
            points = points,
            cursor = controls.playheadMillis?.let { cursorAt(points, it) },
            playing = controls.playing,
            follow = state.newestLoc.takeIf { state.tracking && controls.following },
            request = controls.request,
        )
    }

    /** The camera has made the moves of [step]. */
    fun requestHandled(step: CameraStep) {
        // Stop before the request is cleared, or a state in between would take the camera back to the cursor or the newest loc.
        if (step.taken) playback.update { it.copy(playing = false, following = false) }
        step.handled?.let(selections::mapShown)
    }

    /** *Zoom to selection*: asks the camera for the selection's track. */
    fun zoomToSelection() {
        val selection = selections.selection.value ?: return
        selections.requestMap(MapRequest.ShowSelection(selection, selections.playhead.value))
    }

    /** The edits of the action sheet and the parking card. */
    val editing = LabelEditing(actions, selections, viewModelScope)

    /** Today's date in the device zone, for the date picker. */
    fun today(): LocalDate = LocalDate.now(clock)

    fun setMergeStationary(enabled: Boolean) {
        settings.set(SettingKeys.MAP_MERGE_STATIONARY, enabled)
    }

    fun setShowLegend(expanded: Boolean) {
        settings.set(SettingKeys.MAP_SHOW_LEGEND, expanded)
    }

    fun setLayer(layer: MapLayer, shown: Boolean) {
        settings.set(layer.key, shown)
    }

    fun setShowParkPins(shown: Boolean) {
        settings.set(SettingKeys.MAP_SHOW_PARK_PINS, shown)
    }

    fun setShowRawData(shown: Boolean) {
        settings.set(SettingKeys.MAP_SHOW_RAW_DATA, shown)
    }

    fun setHideInaccurate(enabled: Boolean) {
        settings.set(SettingKeys.MAP_HIDE_INACCURATE, enabled)
    }

    /** A detection slider was released at [position] (0 to 1). */
    fun setDetection(slider: DetectionSlider, position: Float) {
        settings.set(slider.def.key, slider.value(position))
    }

    /** Restores the defaults of every `detection.*` setting. */
    fun resetDetection() {
        val spec = settings.settings.value.spec
        settings.update(detectionSliders(spec).associate { it.def.key to it.def.default })
    }

    fun setTimeFilter(filter: TimeFilter) {
        // One update, so no state pairs the Custom preset with the previous dates.
        settings.update(filter.toSettingValues())
    }

    fun select(selection: Selection) = selections.select(selection)

    fun clearSelection() = selections.clear()

    /** A tap that selects nothing clears the selection, but not one that is hidden with the raw data. */
    fun onNothingTapped() {
        if (showsRawData(settings.settings.value)) clearSelection()
    }

    /** Puts the playhead at [timeMillis], which stops playback. */
    fun movePlayhead(timeMillis: Long) {
        playback.update { it.copy(playing = false) }
        selections.movePlayhead(timeMillis)
    }

    fun setSpeed(speed: PlaybackSpeed) = playback.update { it.copy(speed = speed) }

    /** Plays the track from [startMillis] to [endMillis], starting over when the playhead is at the end; or pauses. */
    fun togglePlay(startMillis: Long, endMillis: Long) {
        if (playback.value.playing) {
            playback.update { it.copy(playing = false) }
            return
        }
        val head = selections.playhead.value
        if (head == null || head >= endMillis || head < startMillis) selections.movePlayhead(startMillis)
        playback.update { it.copy(playing = true, following = false) }
    }

    /** One frame of playback, [elapsedMillis] after the last one. */
    fun advance(elapsedMillis: Long, endMillis: Long) {
        val current = playback.value
        val head = selections.playhead.value
        if (!current.playing || head == null) return
        val step = advancePlayback(head, elapsedMillis, current.speed, endMillis)
        selections.movePlayhead(step.playheadMillis)
        if (!step.playing) playback.update { it.copy(playing = false) }
    }

    fun onUserPan() = playback.update { it.copy(following = false) }

    fun follow() = playback.update { it.copy(following = true) }

    /**
     * Moves the playhead and the camera to the next or previous stop, label or disagreement; false when there is none that way.
     * With the playhead unmoved, previous starts from the end of the track.
     */
    fun navigate(target: NavTarget, forward: Boolean): Boolean {
        val state = uiState.value
        val times = navigationTimes(state, target)
        val head = selections.playhead.value ?: if (forward) Long.MIN_VALUE else Long.MAX_VALUE
        val next = (if (forward) nextAfter(times, head) else previousBefore(times, head)) ?: return false
        movePlayhead(next)
        playback.update { it.copy(following = false) }
        selections.requestMap(MapRequest.ShowPlayhead(next))
        return true
    }

    /** What the loc inspector shows for a tapped single loc; null for a stationary point. */
    fun inspect(point: MapPoint): LocInspection? {
        val state = uiState.value
        val detection = state.detection ?: return null
        if (point.period != null) return null
        return inspectLoc(state.locs, point.time, state.estimates, detection.estimateMaxAge)
    }

    /** What the action sheet offers for the selection. */
    fun actionsFor(selection: Selection, state: MapUiState, playheadMillis: Long?): SelectionActions = selectionActions(
        selection, state.labels, playheadMillis, state.detection?.maxGap?.toMillis() ?: 0L, state.readOnly,
    )

    companion object {
        private const val STOP_TIMEOUT_MILLIS = 5_000L
    }

    private fun showsRawData(settings: Settings): Boolean = settings[SettingKeys.MAP_SHOW_RAW_DATA]

    private fun controlsOf(
        selection: Selection?,
        playheadMillis: Long?,
        playback: Playback,
        request: MapRequest?,
        rawData: Boolean,
    ) = if (rawData) {
        MapControls(selection, playheadMillis, playback.playing, playback.speed, playback.following, request)
    } else {
        MapControls(speed = playback.speed, following = false, request = request)
    }
}

private fun mapUiState(view: TrackView, features: MapFeatures): MapUiState {
    val track = view.track
    val locs = track.log.locs
    return MapUiState(
        features,
        MapWindowKey(track.log.time, track.log.source),
        mapFiltersOf(view.settings),
        logIsEmpty = view.logIsEmpty,
        settings = view.settings,
        layers = mapLayersOf(view.settings),
        labels = view.labels,
        parkingMarks = view.parkingMarks,
        disagreements = view.disagreements,
        agreement = agreementCard(
            Agreement.compute(view.labels, track.spans, track.log.window),
            trackCounts(features.points),
            previous = null,
        ),
        detection = track.tuning.detection,
        locs = locs,
        estimates = track.log.estimates,
        newestLoc = locs.lastOrNull()?.let { GeoPoint(it.latitude, it.longitude) },
    )
}

/** The sorted moments the navigation buttons of [target] jump to: stop starts, disagreement starts or label starts. */
fun navigationTimes(state: MapUiState, target: NavTarget): List<Long> = when (target) {
    NavTarget.STOP -> state.features?.points.orEmpty().filter { it.period != null }.map { it.startMillis }
    NavTarget.DISAGREEMENT -> state.disagreements.map { it.startMillis }
    NavTarget.LABEL -> state.labels.map { it.startMillis }
}.sorted()

/**
 * The agreement card's "82 % → 88 %": after a detection setting changed, the percent shown before it; kept while only the log
 * grows, dropped when the labels or the time range change.
 */
private fun withPreviousAgreement(shown: MapUiState?, next: MapUiState): MapUiState {
    val previous = when {
        shown == null || shown.labels != next.labels || shown.filters.time != next.filters.time -> null
        shown.detection != next.detection -> shown.agreement?.percent
        else -> shown.agreement?.previousPercent
    }
    return next.copy(agreement = next.agreement?.copy(previousPercent = previous))
}
