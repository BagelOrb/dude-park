package com.bagelorb.dudepark.feature.timeline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.core.labels.LabelActions
import com.bagelorb.dudepark.core.labels.LabelEditing
import com.bagelorb.dudepark.core.labels.SelectionActions
import com.bagelorb.dudepark.core.labels.selectionActions
import com.bagelorb.dudepark.core.location.LocationPrerequisites
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.selection.MapFocus
import com.bagelorb.dudepark.core.selection.MapRequest
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionStore
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.settings.timeFilterOf
import com.bagelorb.dudepark.core.settings.toSettingValues
import com.bagelorb.dudepark.core.track.AnalysedTrack
import com.bagelorb.dudepark.core.track.TrackAnalysis
import com.bagelorb.dudepark.core.track.TrackView
import com.bagelorb.dudepark.core.track.withTrackData
import com.bagelorb.dudepark.domain.detection.DetectedSpan
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.detection.filterInaccurate
import com.bagelorb.dudepark.domain.labels.Stretch
import com.bagelorb.dudepark.domain.labels.disagreements
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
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
    /**
     * The start of the oldest loc or estimate inside the range (an estimate kept from before the range counts from the range's start), or
     * null without data.
     */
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

/**
 * The Timeline: the analysed track of the map's time range (the shared `map.*` settings, in the `DataSource` view) from [analysis],
 * with its labels; the scroll and zoom (kept here so they survive tab switches and rotation) and the selection and playhead shared
 * with the Map. A viewport that is at the top ("now") follows the clock when new data arrives; one that was scrolled away stays put.
 */
@Suppress("TooManyFunctions") // one method per action of the screen, plus their helpers
class TimelineViewModel(
    analysis: TrackAnalysis,
    private val settings: SettingsAccess,
    private val prerequisites: LocationPrerequisites,
    private val clock: Clock,
    private val selections: SelectionStore,
    actions: LabelActions,
    readOnly: Flow<Boolean>,
    compute: CoroutineDispatcher,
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

    /** The Timeline's data of the newest track, with the view it goes with; null until the log has been read the first time. */
    private val loaded: StateFlow<Pair<TrackView, TimelineData>?> = analysis.view
        .filterNotNull()
        .withTrackData { timelineData(it) }
        .flowOn(compute)
        .tickingOnNewTrack()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

    /** "Now" moves with a new track only: labelling doesn't shift the lanes. */
    private fun Flow<Pair<TrackView, TimelineData>>.tickingOnNewTrack() = flow {
        var ticked: AnalysedTrack? = null
        collect {
            if (it.first.track !== ticked) {
                ticked = it.first.track
                tick()
            }
            emit(it)
        }
    }

    private fun data(): TimelineData? = loaded.value?.second

    /** The day at the top of the screen; its summary is computed again only when the day, the data or the labels change. */
    private data class DayOfData(val date: LocalDate, val data: TimelineData?, val labels: List<Label>) {
        fun sameAs(other: DayOfData) = date == other.date && data === other.data && labels == other.labels
    }

    /** What goes on screen together, so that no state pairs data with the labels or the time range of other data. */
    private data class Content(
        val time: TimeFilter?,
        val data: TimelineData?,
        val labels: List<Label>,
        val disagreements: List<Stretch>,
        val day: DaySummary,
    )

    private val date: Flow<LocalDate> = combine(view, loaded, now) { current, shown, shownNow ->
        headerDay(effective(current, shown?.second, shownNow).topMillis, clock.zone)
    }.distinctUntilChanged()

    private val content: Flow<Content> = combine(date, loaded) { day, shown ->
        DayOfData(day, shown?.second, shown?.first?.labels.orEmpty()) to shown?.first
    }
        .distinctUntilChanged { old, new -> old.first.sameAs(new.first) && old.second?.disagreements == new.second?.disagreements }
        .map { (day, shown) ->
            val data = day.data
            val summary = daySummary(
                day.date, clock.zone, data?.points.orEmpty(), data?.spans.orEmpty(), day.labels, data?.maxGap ?: Duration.ZERO,
                data?.window ?: TimeWindow(null, null),
            )
            Content(shown?.track?.log?.time, data, day.labels, shown?.disagreements.orEmpty(), summary)
        }
        .flowOn(compute)

    private data class Shared(val selection: Selection?, val playheadMillis: Long?, val readOnly: Boolean)

    private val shared = combine(selections.selection, selections.playhead, readOnly, ::Shared)

    private val position = combine(view, now, ::Pair)

    // The settings only give the time range while there is no data yet: from then on it changes together with the data.
    val uiState: StateFlow<TimelineUiState> =
        combine(content, position, settings.settings, shared) { known, place, currentSettings, picked ->
            val (current, shownNow) = place
            val viewport = effective(current, known.data, shownNow)
            val today = LocalDate.now(clock)
            val shown = headerDay(viewport.topMillis, clock.zone)
            TimelineUiState(
                known.time ?: timeFilterOf(currentSettings), known.data, viewport, prerequisites.activityRecognitionGranted(),
                labels = known.labels,
                disagreements = known.disagreements,
                day = known.day,
                zone = clock.zone,
                selection = picked.selection,
                playheadMillis = picked.playheadMillis,
                readOnly = picked.readOnly,
                canGoToPreviousDay = known.data?.oldestMillis?.let { it < startOfDay(shown, clock.zone) } == true,
                canGoToNextDay = shown < today,
            )
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            TimelineUiState(
                timeFilterOf(settings.settings.value),
                null,
                view.value.viewport,
                prerequisites.activityRecognitionGranted(),
                zone = clock.zone,
            ),
        )

    /** The edits of the action sheet and of dragged labels. */
    val editing = LabelEditing(actions, selections, viewModelScope)

    init {
        // *Show in Timeline*: the request is answered once the log has been read, so the clamping knows where the data starts.
        viewModelScope.launch {
            selections.timelineRequest.filterNotNull().collect { timeMillis ->
                val data = loaded.filterNotNull().first().second
                val selection = selections.selection.value
                val from = selection?.startMillis ?: timeMillis
                val to = selection?.endMillis ?: timeMillis
                tick()
                view.value = View(view.value.viewport.showing(from, to, data.oldestMillis, now.value, firstDayEnd(data)), followNow = false)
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
    fun zoomBy(factor: Float, focalY: Float, heightPx: Float) =
        change { it.zoomedBy(factor, focalY, heightPx, oldest(), now.value, firstDayEnd()) }

    /** A zoom chip: [spanMillis] on the screen's height, around its middle. */
    fun setSpan(spanMillis: Long) = change { it.withSpan(spanMillis, oldest(), now.value, firstDayEnd()) }

    fun goToNow() {
        now.value = clock.millis()
        view.value = View(view.value.viewport.copy(topMillis = now.value), followNow = true)
    }

    fun goToDay(date: LocalDate) = change { it.copy(topMillis = topForDay(date, clock.zone)).clamped(oldest(), now.value, firstDayEnd()) }

    fun previousDay() = goToDay(shownDay().minusDays(1))

    fun nextDay() = goToDay(shownDay().plusDays(1))

    private fun shownDay() = headerDay(effective(view.value, data(), now.value).topMillis, clock.zone)

    private fun oldest() = data()?.oldestMillis

    private fun firstDayEnd() = firstDayEnd(data())

    private fun change(transform: (TimelineViewport) -> TimelineViewport) = view.update { current ->
        val moved = transform(effective(current, data(), now.value))
        View(moved, followNow = moved.topMillis >= now.value)
    }

    /**
     * Moves the playhead and the screen to the start of the next disagreement, [older] or newer than the playhead (when it is not on
     * screen, than the middle of the screen).
     */
    fun jumpToDisagreement(older: Boolean) {
        val state = uiState.value
        val viewport = effective(view.value, data(), now.value)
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
    fun showOnMap() = selections.requestMap(MapRequest.ShowSelection(selections.selection.value, selections.playhead.value))

    /** Asks the Map to show [focus]; the caller switches tabs. */
    fun showOnMap(focus: MapFocus) = selections.requestMap(MapRequest.Place(focus))

    /** What the action sheet offers for the selection. */
    fun actionsFor(state: TimelineUiState, selection: Selection): SelectionActions = selectionActions(
        selection, state.labels, state.playheadMillis, state.data?.maxGap?.toMillis() ?: 0L, state.readOnly,
    )

    companion object {
        private const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}

private fun timelineData(track: AnalysedTrack): TimelineData {
    val detection = track.tuning.detection
    val locList = track.log.locs
    val estimates = track.log.estimates
    val points = track.points.map { it.point }
    val shownLocs = filterInaccurate(locList, detection.accuracyLimitMeters)
    val speeds = speedSeries(shownLocs, detection.maxGap)
    val recorded = LongArray(locList.size + estimates.size)
    locList.forEachIndexed { i, loc -> recorded[i] = loc.time.toEpochMilli() }
    estimates.forEachIndexed { i, estimate -> recorded[locList.size + i] = estimate.time.toEpochMilli() }
    recorded.sort()
    val snap = LongArray(shownLocs.size + 2 * points.size)
    var n = 0
    shownLocs.forEach { snap[n++] = it.time.toEpochMilli() }
    points.forEach {
        snap[n++] = it.time.toEpochMilli()
        snap[n++] = it.endTime.toEpochMilli()
    }
    snap.sort()
    val marks = trackMarks(track.points)
    return TimelineData(
        estimateBars(estimates, detection.estimateMaxAge),
        marks,
        oldestMillis(locList, estimates, track.log.window.fromMillis),
        detection.estimateMaxAge,
        points = points,
        spans = track.spans,
        gaps = recordingGaps(recorded, detection.maxGap.toMillis()),
        speeds = speeds,
        maxSpeed = speeds.maxOfOrNull { it.metersPerSecond } ?: 0f,
        maxGap = detection.maxGap,
        moves = moveSpans(marks),
        window = track.log.window,
        snapTimes = snap,
    )
}

/**
 * The earliest of the first loc and the first estimate; an estimate kept from before [windowStartMillis] counts from the window's start.
 */
private fun oldestMillis(locList: List<Loc>, estimateList: List<ActivityEstimate>, windowStartMillis: Long?): Long? {
    val times = locList.map { it.time.toEpochMilli() } +
        estimateList.map { maxOf(it.time.toEpochMilli(), windowStartMillis ?: Long.MIN_VALUE) }
    return times.minOrNull()
}
