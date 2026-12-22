package com.bagelorb.dudepark.feature.timeline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LabelRepository
import com.bagelorb.dudepark.core.data.LocationFixRepository
import com.bagelorb.dudepark.core.labels.EditOutcome
import com.bagelorb.dudepark.core.labels.LabelActions
import com.bagelorb.dudepark.core.labels.Selection
import com.bagelorb.dudepark.core.labels.SelectionActions
import com.bagelorb.dudepark.core.labels.SelectionKind
import com.bagelorb.dudepark.core.labels.SelectionStore
import com.bagelorb.dudepark.core.labels.Undo
import com.bagelorb.dudepark.core.labels.detectedSpans
import com.bagelorb.dudepark.core.labels.endTime
import com.bagelorb.dudepark.core.labels.selectionActions
import com.bagelorb.dudepark.core.location.LocationPrerequisites
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.settings.TimeFilter
import com.bagelorb.dudepark.core.settings.timeFilterOf
import com.bagelorb.dudepark.core.settings.toSettingValues
import com.bagelorb.dudepark.domain.detection.DetectionSettings
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.detection.detectTrack
import com.bagelorb.dudepark.domain.detection.filterInaccurate
import com.bagelorb.dudepark.domain.labels.DetectedSpan
import com.bagelorb.dudepark.domain.labels.MergeDirection
import com.bagelorb.dudepark.domain.labels.Stretch
import com.bagelorb.dudepark.domain.labels.disagreements
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What the Timeline draws, in the time range: the Activity lane's bars, the Detection lane's marks and spans, the recording gaps and
 * the speeds, and where the oldest data starts.
 */
data class TimelineData(
    val bars: List<EstimateBar>,
    val marks: List<TrackMark>,
    /** The start of the oldest loc or estimate inside the range (an estimate kept from before the range counts from the range's start), or null without data. */
    val oldestMillis: Long?,
    val estimateMaxAge: Duration,
    val points: List<TrackPoint> = emptyList(),
    val spans: List<DetectedSpan> = emptyList(),
    val gaps: List<Stretch> = emptyList(),
    val speeds: List<SpeedPoint> = emptyList(),
    /** The fastest speed of the range: the Speed lane's axis. */
    val maxSpeed: Float = 0f,
    val maxGap: Duration = Duration.ZERO,
    /** The Moves of the Detection lane, oldest first. */
    val moves: List<MoveSpan> = emptyList(),
    /** The time range the data is of. */
    val window: TimeWindow = TimeWindow(null, null),
    /** The sorted times of the locs and of the edges of the detected spans, which a dragged handle snaps to. */
    val snapTimes: LongArray = LongArray(0),
)

/** [data] is null until the log has been read the first time. [viewport] is the scroll and zoom, already clamped to the data. */
data class TimelineUiState(
    val filter: TimeFilter,
    val data: TimelineData?,
    val viewport: TimelineViewport,
    /** Without the activity recognition permission no estimates are recorded. */
    val activityPermissionGranted: Boolean,
    val labels: List<Label> = emptyList(),
    /** The labelled stretches where detection says another class, oldest first. */
    val disagreements: List<Stretch> = emptyList(),
    /** The summary of the day at the top of the screen. */
    val day: DaySummary? = null,
    val zone: ZoneId = ZoneId.systemDefault(),
    val selection: Selection? = null,
    val playheadMillis: Long? = null,
    val readOnly: Boolean = false,
    val canGoToPreviousDay: Boolean = false,
    val canGoToNextDay: Boolean = false,
)

/** What the Timeline reads and changes besides the log: the labels of the view, whether it is [readOnly] and the [actions] that edit. */
class TimelineSources(
    val labels: LabelRepository? = null,
    val readOnly: Flow<Boolean> = flowOf(false),
    val actions: LabelActions? = null,
    val compute: CoroutineDispatcher = Dispatchers.Unconfined,
)

/**
 * The Timeline: the data of the map's time range (the shared `map.*` settings, in the `DataSource` view), the labels, the scroll and
 * zoom (kept here so they survive tab switches and rotation) and the selection and playhead shared with the Map. A viewport that is at
 * the top ("now") follows the clock when new data arrives; one that was scrolled away stays put.
 */
class TimelineViewModel(
    private val fixes: LocationFixRepository,
    private val estimates: ActivityEstimateRepository,
    private val settings: SettingsAccess,
    private val prerequisites: LocationPrerequisites,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val selections: SelectionStore = SelectionStore(),
    private val sources: TimelineSources = TimelineSources(),
) : ViewModel() {
    /** The scroll and zoom as the user left them; [followNow] means the top is "now", whatever the clock says at the next emission. */
    private data class View(val viewport: TimelineViewport, val followNow: Boolean)

    private val view = MutableStateFlow(View(TimelineViewport.initial(clock.millis()), followNow = true))

    /**
     * The "now" a following view has at its top. It only moves on a [tick] or new data, never during a gesture, so that nothing
     * shifts under a finger.
     */
    private val now = MutableStateFlow(clock.millis())
    private var gesture = false

    /** Moves "now" on; the screen calls this once a minute. Ignored while a finger is down. */
    fun tick() {
        if (!gesture) now.value = clock.millis()
    }

    /** A finger went down on the lanes ([active]) or the last one lifted. */
    fun setGesture(active: Boolean) {
        gesture = active
    }

    /**
     * The one place the Timeline reads the log: the locs and the estimates of [window]. The repositories and settings are those of the
     * `DataSource` (T14), so the tab shows the user's own data or an opened export, as the map does.
     */
    private fun observeLog(window: TimeWindow, estimateMaxAge: Duration): Flow<Pair<List<LocationFix>, List<ActivityEstimate>>> =
        combine(fixes.observeBetween(window), estimates.observeBetween(window, estimateMaxAge)) { fixList, estimateList -> fixList to estimateList }

    private val range = settings.settings.map { timeFilterOf(it) to DetectionSettings.from(it).estimateMaxAge }.distinctUntilChanged()

    /** The settings the detection depends on: a change of another setting recomputes nothing. */
    private data class Tuning(val detection: DetectionSettings, val mergeStationary: Boolean, val hideInaccurate: Boolean)

    private val tuning = settings.settings
        .map { Tuning(DetectionSettings.from(it), it.bool(SettingKeys.MAP_MERGE_STATIONARY), it.bool(SettingKeys.MAP_HIDE_INACCURATE)) }
        .distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val data: StateFlow<TimelineData?> = range.flatMapLatest { (filter, estimateMaxAge) ->
        val window = filter.window(clock)
        // A newer input cancels a recompute that is still running: the segmentation is O(m²) in the locs of a block.
        combine(observeLog(window, estimateMaxAge), tuning, ::Pair).mapLatest { (log, current) ->
            val (fixList, estimateList) = log
            val context = currentCoroutineContext()
            val points = detectTrack(fixList, estimateList, current.detection, current.mergeStationary, current.hideInaccurate) {
                context.ensureActive()
            }.sortedBy { it.time }
            timelineData(fixList, estimateList.sortedBy { it.time }, points, current.detection, current.hideInaccurate, window)
        }.flowOn(sources.compute)
    }.onEach { tick() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val labels: StateFlow<List<Label>> = range.flatMapLatest { (filter, _) ->
        sources.labels?.observeBetween(filter.window(clock)) ?: flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    private val disagreeing: Flow<List<Stretch>> =
        combine(data, labels) { loaded, current -> disagreements(current, loaded?.spans.orEmpty()) }.flowOn(sources.compute)

    /** The day at the top, and its summary; computed again only when the day or the data changes, not on every scroll frame. */
    private val day: Flow<DaySummary> = combine(
        combine(view, data, now) { current, loaded, shownNow -> headerDay(effective(current, loaded, shownNow).topMillis, clock.zone) }
            .distinctUntilChanged(),
        data,
        labels,
    ) { date, loaded, current ->
        daySummary(
            date, clock.zone, loaded?.points.orEmpty(), loaded?.spans.orEmpty(), current, loaded?.maxGap ?: Duration.ZERO,
            loaded?.window ?: TimeWindow(null, null),
        )
    }.flowOn(sources.compute)

    private data class Truth(val labels: List<Label>, val disagreements: List<Stretch>, val day: DaySummary)

    private data class Shared(val selection: Selection?, val playheadMillis: Long?, val readOnly: Boolean)

    private val truth = combine(labels, disagreeing, day, ::Truth)

    private val shared = combine(selections.selection, selections.playhead, sources.readOnly, ::Shared)

    private val position = combine(view, now, ::Pair)

    val uiState: StateFlow<TimelineUiState> = combine(data, position, settings.settings, truth, shared) { loaded, (current, shownNow), currentSettings, known, picked ->
        val viewport = effective(current, loaded, shownNow)
        val today = LocalDate.now(clock)
        TimelineUiState(
            timeFilterOf(currentSettings), loaded, viewport, prerequisites.activityRecognitionGranted(),
            labels = known.labels,
            disagreements = known.disagreements,
            day = known.day,
            zone = clock.zone,
            selection = picked.selection,
            playheadMillis = picked.playheadMillis,
            readOnly = picked.readOnly,
            canGoToPreviousDay = loaded?.oldestMillis?.let { it < startOfDay(headerDay(viewport.topMillis, clock.zone), clock.zone) } == true,
            canGoToNextDay = headerDay(viewport.topMillis, clock.zone) < today,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        TimelineUiState(timeFilterOf(settings.settings.value), null, view.value.viewport, prerequisites.activityRecognitionGranted(), zone = clock.zone),
    )

    private val outcomes = MutableSharedFlow<EditOutcome>(extraBufferCapacity = 8)

    /** How each edit ended, for the snackbar. */
    val edits: SharedFlow<EditOutcome> = outcomes.asSharedFlow()

    init {
        // *Show in Timeline*: the request is answered once the log has been read, so the clamping knows where the data starts.
        viewModelScope.launch {
            selections.timelineRequest.filterNotNull().collect { timeMillis ->
                val loaded = data.filterNotNull().first()
                val selection = selections.selection.value
                val from = selection?.startMillis ?: timeMillis
                val to = selection?.endMillis ?: timeMillis
                tick()
                view.value = View(view.value.viewport.showing(from, to, loaded.oldestMillis, now.value, firstDayEnd(loaded)), followNow = false)
                selections.timelineShown()
            }
        }
    }

    /** The viewport to show: at [shownNow] when it follows it, else the user's, clamped to the data (the range may have changed). */
    private fun effective(current: View, loaded: TimelineData?, shownNow: Long): TimelineViewport =
        if (current.followNow) {
            current.viewport.copy(topMillis = shownNow)
        } else {
            current.viewport.clamped(loaded?.oldestMillis, shownNow, firstDayEnd(loaded))
        }

    /** The end of the day the data starts on. */
    private fun firstDayEnd(loaded: TimelineData?): Long =
        loaded?.oldestMillis?.let { topForDay(Instant.ofEpochMilli(it).atZone(clock.zone).toLocalDate(), clock.zone) } ?: Long.MAX_VALUE

    /** Drag by [dyPx] on a screen [heightPx] tall (positive is down, towards now). */
    fun scrollBy(dyPx: Float, heightPx: Float) = change { it.scrolledBy(dyPx, heightPx, oldest(), now.value, firstDayEnd()) }

    /** Pinch or double-tap by [factor] (above 1 zooms in) around [focalY]. */
    fun zoomBy(factor: Float, focalY: Float, heightPx: Float) = change { it.zoomedBy(factor, focalY, heightPx, oldest(), now.value, firstDayEnd()) }

    /** A zoom chip: [spanMillis] on the screen's height, around its middle. */
    fun setSpan(spanMillis: Long) = change { it.withSpan(spanMillis, oldest(), now.value, firstDayEnd()) }

    fun goToNow() {
        now.value = clock.millis()
        view.value = View(view.value.viewport.copy(topMillis = now.value), followNow = true)
    }

    fun goToDay(date: LocalDate) = change { it.copy(topMillis = topForDay(date, clock.zone)).clamped(oldest(), now.value, firstDayEnd()) }

    fun previousDay() = goToDay(shownDay().minusDays(1))

    fun nextDay() = goToDay(shownDay().plusDays(1))

    private fun shownDay() = headerDay(effective(view.value, data.value, now.value).topMillis, clock.zone)

    private fun oldest() = data.value?.oldestMillis

    private fun firstDayEnd() = firstDayEnd(data.value)

    private fun change(transform: (TimelineViewport) -> TimelineViewport) = view.update { current ->
        val moved = transform(effective(current, data.value, now.value))
        View(moved, followNow = moved.topMillis >= now.value)
    }

    /**
     * Moves the playhead and the screen to the start of the next disagreement, [older] or newer than the playhead (when it is not on
     * screen, than the middle of the screen).
     */
    fun jumpToDisagreement(older: Boolean) {
        val state = uiState.value
        val viewport = effective(view.value, data.value, now.value)
        val middle = viewport.topMillis - viewport.spanMillis / 2
        val from = selections.playhead.value?.takeIf { it in (viewport.topMillis - viewport.spanMillis)..viewport.topMillis } ?: middle
        val starts = state.disagreements.map { it.startMillis }
        val target = (if (older) starts.lastOrNull { it < from } else starts.firstOrNull { it > from }) ?: return
        selections.movePlayhead(target)
        change { it.showing(target, target, oldest(), now.value, firstDayEnd()) }
    }

    /** The same shared `map.timeRange` setting as the map's Filters sheet. */
    fun setTimeFilter(filter: TimeFilter) {
        settings.update(filter.toSettingValues())
    }

    /** Today's date, for the date picker. */
    fun today(): LocalDate = LocalDate.now(clock)

    fun select(selection: Selection) = selections.select(selection)

    fun clearSelection() = selections.clear()

    fun movePlayhead(timeMillis: Long) = selections.movePlayhead(timeMillis)

    /** Zooms the screen to the selection. */
    fun zoomToSelection() {
        val selection = selections.selection.value ?: return
        val length = maxOf(selection.lengthMillis + selection.lengthMillis / 4, TimelineSpan.MIN_MILLIS)
        change {
            val middle = selection.startMillis + selection.lengthMillis / 2
            TimelineViewport(middle + length / 2, length.coerceAtMost(TimelineSpan.MAX_MILLIS)).clamped(oldest(), now.value, firstDayEnd())
        }
    }

    /** Asks the Map to show the selection or playhead; the caller switches tabs. */
    fun showOnMap() = selections.requestMap()

    /** What the action sheet offers for the selection. */
    fun actionsFor(state: TimelineUiState, selection: Selection): SelectionActions = selectionActions(
        selection, state.labels, state.playheadMillis, state.data?.maxGap?.toMillis() ?: 0L, state.readOnly || sources.actions == null,
    )

    fun assign(labelClass: LabelClass, note: String?) = editSelection { assign(it.startMillis, it.endMillis, labelClass, note) }

    fun clearLabel() = editSelection { clear(it.startMillis, it.endMillis) }

    fun split(labelId: Long, atMillis: Long) = edit { split(labelId, atMillis) }

    fun merge(labelId: Long, direction: MergeDirection) = edit { merge(labelId, direction) }

    /** A label's edge was dragged; the label stays selected, so it can be dragged again. */
    fun resize(label: Label, startMillis: Long, endMillis: Long) = edit {
        resize(label.id, startMillis, endMillis).also {
            if (it is EditOutcome.Edited) selections.select(Selection(it.startMillis, it.endMillis, SelectionKind.RANGE))
        }
    }

    /** The boundary of two labels was dragged; the one that was selected stays selected. */
    fun moveBoundary(before: Label, after: Label, atMillis: Long) {
        val start = selections.selection.value?.startMillis
        edit {
            moveBoundary(before.id, after.id, atMillis).also {
                if (it !is EditOutcome.Edited || start == null) return@also
                if (start >= before.startMillis && start < before.endMillis) {
                    selections.select(Selection(before.startMillis, atMillis, SelectionKind.RANGE))
                } else if (start >= after.startMillis && start < after.endMillis) {
                    selections.select(Selection(atMillis, after.endMillis, SelectionKind.RANGE))
                }
            }
        }
    }

    fun markParking() = editSelection {
        val latitude = it.latitude
        val longitude = it.longitude
        if (latitude == null || longitude == null) EditOutcome.Refused else addParkingMark(it.startMillis, latitude, longitude)
    }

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
            fixes: LocationFixRepository,
            estimates: ActivityEstimateRepository,
            settings: SettingsAccess,
            prerequisites: LocationPrerequisites,
            selections: SelectionStore,
            sources: TimelineSources,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { TimelineViewModel(fixes, estimates, settings, prerequisites, Clock.systemDefaultZone(), selections, sources) }
        }
    }
}

/** [estimates] sorted by time. */
private fun timelineData(
    fixList: List<LocationFix>,
    estimates: List<ActivityEstimate>,
    points: List<TrackPoint>,
    detection: DetectionSettings,
    hideInaccurate: Boolean,
    window: TimeWindow,
): TimelineData {
    val spans = detectedSpans(points, estimates, detection.estimateMaxAge, detection.maxGap)
    val shownFixes = if (hideInaccurate) filterInaccurate(fixList, detection.accuracyLimitMeters) else fixList
    val speeds = speedSeries(shownFixes.sortedBy { it.time }, detection.maxGap)
    val recorded = LongArray(fixList.size + estimates.size)
    fixList.forEachIndexed { i, fix -> recorded[i] = fix.time.toEpochMilli() }
    estimates.forEachIndexed { i, estimate -> recorded[fixList.size + i] = estimate.time.toEpochMilli() }
    recorded.sort()
    val snap = LongArray(shownFixes.size + 2 * points.size)
    var n = 0
    shownFixes.forEach { snap[n++] = it.time.toEpochMilli() }
    points.forEach {
        snap[n++] = it.time.toEpochMilli()
        snap[n++] = it.endTime.toEpochMilli()
    }
    snap.sort()
    val marks = trackMarks(points, estimates, detection.estimateMaxAge)
    return TimelineData(
        estimateBars(estimates, detection.estimateMaxAge),
        marks,
        oldestMillis(fixList, estimates, window.fromMillis),
        detection.estimateMaxAge,
        points = points,
        spans = spans,
        gaps = recordingGaps(recorded, detection.maxGap.toMillis()),
        speeds = speeds,
        maxSpeed = speeds.maxOfOrNull { it.metersPerSecond } ?: 0f,
        maxGap = detection.maxGap,
        moves = moveSpans(marks),
        window = window,
        snapTimes = snap,
    )
}

/** The earliest of the first loc and the first estimate; an estimate kept from before [windowStartMillis] counts from the window's start. */
private fun oldestMillis(fixList: List<LocationFix>, estimateList: List<ActivityEstimate>, windowStartMillis: Long?): Long? {
    val times = fixList.map { it.time.toEpochMilli() } + estimateList.map { maxOf(it.time.toEpochMilli(), windowStartMillis ?: Long.MIN_VALUE) }
    return times.minOrNull()
}
