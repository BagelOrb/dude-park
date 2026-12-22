package com.bagelorb.dudepark.feature.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LocationFixRepository
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.settings.TimeFilter
import com.bagelorb.dudepark.core.settings.timeFilterOf
import com.bagelorb.dudepark.core.settings.toSettingValues
import com.bagelorb.dudepark.domain.detection.DetectionSettings
import com.bagelorb.dudepark.domain.detection.detectTrack
import com.bagelorb.dudepark.core.labels.EditOutcome
import com.bagelorb.dudepark.core.labels.LabelActions
import com.bagelorb.dudepark.core.labels.Selection
import com.bagelorb.dudepark.core.labels.SelectionActions
import com.bagelorb.dudepark.core.labels.Undo
import com.bagelorb.dudepark.core.labels.selectionActions
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.domain.labels.Agreement
import com.bagelorb.dudepark.domain.labels.MergeDirection
import com.bagelorb.dudepark.domain.labels.Stretch
import com.bagelorb.dudepark.domain.labels.disagreements
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The filters of explore mode: the `map.*` settings, plus the detection settings the Filters sheet edits. */
data class MapFilters(
    /** The part of the log to show; the time window is applied before merging. */
    val time: TimeFilter,
    /** Merge periods of standing still into one point (`mergeStationaryPeriods`). */
    val mergeStationary: Boolean,
    /** Hide fixes with no accuracy or an accuracy worse than [accuracyLimitMeters] (`filterInaccurate`), before merging. */
    val hideInaccurate: Boolean,
    /** The worst accuracy in metres that is still shown while [hideInaccurate] is on. */
    val accuracyLimitMeters: Int,
    /** The significance level α of the statistical tests of merging, in percent. */
    val significancePercent: Double,
    /** Whether the legend on the map is expanded (it is a small chip when not). */
    val showLegend: Boolean,
)

/** The filters the [settings] describe (the time filter is the one of the settings; the ViewModel replaces it while a window loads). */
fun mapFiltersOf(settings: Settings) = MapFilters(
    time = timeFilterOf(settings),
    mergeStationary = settings.bool(SettingKeys.MAP_MERGE_STATIONARY),
    hideInaccurate = settings.bool(SettingKeys.MAP_HIDE_INACCURATE),
    accuracyLimitMeters = settings.int(SettingKeys.ACCURACY_LIMIT_METERS),
    significancePercent = settings.double(SettingKeys.SIGNIFICANCE_PERCENT),
    showLegend = settings.bool(SettingKeys.MAP_SHOW_LEGEND),
)

/** Which layers of the map are drawn (the `map.show*` settings). */
data class MapLayers(
    val labels: Boolean = true,
    val detection: Boolean = true,
    val disagreement: Boolean = true,
    val parking: Boolean = true,
    val segments: Boolean = true,
) {
    /** The segment ticks mark the detected track, so they go when the detection layer does. */
    val ticks: Boolean get() = segments && detection
}

enum class MapLayer(val key: String) {
    LABELS(SettingKeys.MAP_SHOW_LABELS),
    DETECTION(SettingKeys.MAP_SHOW_DETECTION),
    DISAGREEMENT(SettingKeys.MAP_SHOW_DISAGREEMENT),
    PARKING(SettingKeys.MAP_SHOW_PARKING),
    SEGMENTS(SettingKeys.MAP_SHOW_SEGMENTS),
}

fun mapLayersOf(settings: Settings) = MapLayers(
    labels = settings.bool(SettingKeys.MAP_SHOW_LABELS),
    detection = settings.bool(SettingKeys.MAP_SHOW_DETECTION),
    disagreement = settings.bool(SettingKeys.MAP_SHOW_DISAGREEMENT),
    parking = settings.bool(SettingKeys.MAP_SHOW_PARKING),
    segments = settings.bool(SettingKeys.MAP_SHOW_SEGMENTS),
)

/** What the controls hold that is not a setting: the selection and playhead the tabs share, playback and the camera follow. */
data class MapControls(
    val selection: Selection? = null,
    /** Null until the playhead has been moved: it is then at the end of the track. */
    val playheadMillis: Long? = null,
    val playing: Boolean = false,
    val speed: PlaybackSpeed = PlaybackSpeed.MINUTE,
    /** Whether the camera follows the newest loc while tracking; a pan turns it off. */
    val following: Boolean = true,
    /** Counts the moves the camera should make to the playhead (navigation). */
    val cameraRequest: Int = 0,
)

/** What the previous and next buttons jump between. */
enum class NavTarget { STOP, DISAGREEMENT, LABEL }

/**
 * [features] is null until the location log has been read the first time. They belong to [filters]`.time`: a state never pairs a
 * new time filter with the features of the previous one. [logIsEmpty] tells an empty log from a range without fixes.
 */
data class MapUiState(
    val features: MapFeatures? = null,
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
    val locs: List<LocationFix> = emptyList(),
    val estimates: List<ActivityEstimate> = emptyList(),
    val readOnly: Boolean = false,
    val tracking: Boolean = false,
    /** The newest recorded loc, for *Follow live*. */
    val newestLoc: GeoPoint? = null,
)

/**
 * The location log, inside the chosen time range, as map features; follows the log, so new fixes appear while the map is open.
 * The filters are settings (`map.*`, `detection.*`), so they survive a restart and follow a change made in the Settings screen.
 * The labels, parking marks, selection and playback of the dashboard controls come from [sources].
 */
class MapViewModel(
    private val repository: LocationFixRepository,
    private val activityRepository: ActivityEstimateRepository,
    private val settings: SettingsAccess,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val sources: MapSources = MapSources(),
) : ViewModel() {
    private val selections = sources.selections

    /** The raw data of a window. */
    private data class Log(val fixes: List<LocationFix>, val estimates: List<ActivityEstimate>, val count: Int)

    private data class Ground(val labels: List<Label>, val marks: List<ParkingMark>)

    /** What the detection depends on, to reuse its result when something else changed (a layer, a label). */
    private data class TrackKey(
        val fixes: List<LocationFix>,
        val estimates: List<ActivityEstimate>,
        val detection: DetectionSettings,
        val mergeStationary: Boolean,
        val hideInaccurate: Boolean,
    )

    // The window is computed each time the time filter changes or the collection starts, not every minute.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val computed: Flow<MapUiState> = settings.settings
        .map { timeFilterOf(it) to DetectionSettings.from(it).estimateMaxAge }
        .distinctUntilChanged()
        .flatMapLatest { (time, estimateMaxAge) ->
            val window = time.window(clock)
            var cache: Pair<TrackKey, MapFeatures>? = null
            val log = combine(
                repository.observeBetween(window),
                activityRepository.observeBetween(window, estimateMaxAge),
                repository.observeCount(),
                ::Log,
            )
            val ground = combine(sources.labels.observeBetween(window), sources.parkingMarks.observeBetween(window), ::Ground)
            // A newer input cancels a recompute that is still running.
            combine(log, ground, settings.settings, ::Triple).mapLatest { (data, truth, current) ->
                withContext(sources.compute) {
                    val detection = DetectionSettings.from(current)
                    val filters = mapFiltersOf(current).copy(time = time)
                    val key = TrackKey(data.fixes, data.estimates, detection, filters.mergeStationary, filters.hideInaccurate)
                    val features = cache?.takeIf { it.first == key }?.second ?: run {
                        val check = {
                            sources.onCheckpoint()
                            coroutineContext.ensureActive()
                        }
                        // The order: time window (in the query), then the detection pipeline (merging, then hiding for the display).
                        val trackPoints = detectTrack(data.fixes, data.estimates, detection, filters.mergeStationary, filters.hideInaccurate, check)
                        buildMapFeatures(trackPoints, data.estimates, detection.estimateMaxAge, detection.maxGap, check).also { cache = key to it }
                    }
                    val spans = detectionSpans(features)
                    MapUiState(
                        features,
                        filters,
                        logIsEmpty = data.count == 0,
                        settings = current,
                        layers = mapLayersOf(current),
                        labels = truth.labels,
                        parkingMarks = truth.marks,
                        disagreements = disagreements(truth.labels, spans),
                        agreement = agreementCard(
                            Agreement.compute(truth.labels, spans, window),
                            trackCounts(features.points, detection.maxGap),
                            previous = null,
                        ),
                        detection = detection,
                        locs = data.fixes,
                        estimates = data.estimates,
                        newestLoc = data.fixes.lastOrNull()?.let { GeoPoint(it.latitude, it.longitude) },
                    )
                }
            }
        }

    val uiState: StateFlow<MapUiState> = computed
        .scan(null as MapUiState?, ::withPreviousAgreement)
        .filterNotNull()
        .combine(combine(sources.readOnly, sources.isTracking, ::Pair)) { state, (readOnly, tracking) ->
            state.copy(readOnly = readOnly, tracking = tracking)
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            MapUiState(filters = mapFiltersOf(settings.settings.value), settings = settings.settings.value, layers = mapLayersOf(settings.settings.value)),
        )

    private data class Playback(val playing: Boolean = false, val speed: PlaybackSpeed = PlaybackSpeed.MINUTE, val following: Boolean = true, val cameraRequest: Int = 0)

    private val playback = MutableStateFlow(Playback())

    val controls: StateFlow<MapControls> = combine(selections.selection, selections.playhead, playback, ::controlsOf)
        .stateIn(viewModelScope, SharingStarted.Eagerly, controlsOf(selections.selection.value, selections.playhead.value, playback.value))

    /** True while another tab asked the Map to show the selection or the playhead. */
    val mapRequest: StateFlow<Boolean> = selections.mapRequest

    fun mapShown() = selections.mapShown()

    /**
     * Whether [state]'s features are those of the time range chosen now. After the range changed on another tab they lag behind, and a
     * camera move made then would be undone by the fit of the new range.
     */
    fun showsCurrentRange(state: MapUiState): Boolean = state.features != null && state.filters.time == timeFilterOf(settings.settings.value)

    private val outcomes = MutableSharedFlow<EditOutcome>(extraBufferCapacity = 8)

    /** How each edit of the action sheet ended, for the snackbar. */
    val edits: SharedFlow<EditOutcome> = outcomes.asSharedFlow()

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

    fun setHideInaccurate(enabled: Boolean) {
        settings.set(SettingKeys.MAP_HIDE_INACCURATE, enabled)
    }

    /** A detection slider was released at [value] (an `Int` or a `Double`, by the setting). */
    fun setDetection(key: String, value: Any) {
        settings.set(key, value)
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
        playback.update { it.copy(following = false, cameraRequest = it.cameraRequest + 1) }
        return true
    }

    /** What the loc inspector shows for a tapped single loc; null for a stationary point. */
    fun inspect(point: FixPoint): LocInspection? {
        val state = uiState.value
        val detection = state.detection ?: return null
        if (point.period != null) return null
        return inspectLoc(state.locs, point.time, state.estimates, detection.estimateMaxAge)
    }

    /** What the action sheet offers for the selection. */
    fun actionsFor(selection: Selection, state: MapUiState, playheadMillis: Long?): SelectionActions = selectionActions(
        selection, state.labels, playheadMillis, state.detection?.maxGap?.toMillis() ?: 0L, state.readOnly || sources.actions == null,
    )

    fun assign(labelClass: LabelClass, note: String?) = editSelection { assign(it.startMillis, it.endMillis, labelClass, note) }

    fun clearLabel() = editSelection { clear(it.startMillis, it.endMillis) }

    fun split(labelId: Long, atMillis: Long) = edit { split(labelId, atMillis) }

    fun merge(labelId: Long, direction: MergeDirection) = edit { merge(labelId, direction) }

    fun markParking() = editSelection {
        val latitude = it.latitude
        val longitude = it.longitude
        if (latitude == null || longitude == null) EditOutcome.Refused else addParkingMark(it.startMillis, latitude, longitude)
    }

    fun deleteParkingMark(mark: ParkingMark) = edit { deleteParkingMark(mark.id, mark.timeMillis) }

    fun undo(undo: Undo) {
        val actions = sources.actions ?: return
        viewModelScope.launch { actions.undo(undo) }
    }

    private fun editSelection(block: suspend LabelActions.(Selection) -> EditOutcome) {
        val selection = selections.selection.value ?: return
        edit { block(selection) }
    }

    private fun edit(block: suspend LabelActions.() -> EditOutcome) {
        val actions = sources.actions ?: return
        viewModelScope.launch { outcomes.emit(actions.block()) }
    }

    companion object {
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        fun factory(
            repository: LocationFixRepository,
            activityRepository: ActivityEstimateRepository,
            settings: SettingsAccess,
            sources: MapSources,
            clock: Clock = Clock.systemDefaultZone(),
        ): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { MapViewModel(repository, activityRepository, settings, clock, sources) }
            }
    }

    private fun controlsOf(selection: Selection?, playheadMillis: Long?, playback: Playback) =
        MapControls(selection, playheadMillis, playback.playing, playback.speed, playback.following, playback.cameraRequest)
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
