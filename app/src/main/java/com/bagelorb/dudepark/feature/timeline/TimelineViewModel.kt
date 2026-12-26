package com.bagelorb.dudepark.feature.timeline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.core.actions.MarkerActions
import com.bagelorb.dudepark.core.actions.MarkerEditing
import com.bagelorb.dudepark.core.actions.SelectionActions
import com.bagelorb.dudepark.core.actions.editsOf
import com.bagelorb.dudepark.core.actions.selectionActions
import com.bagelorb.dudepark.core.location.LocationPrerequisites
import com.bagelorb.dudepark.core.model.ActivityEstimate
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
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import com.bagelorb.dudepark.domain.classification.PeriodEdits
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.detection.countedLocs
import java.time.Clock
import java.time.Duration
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
 * What the Timeline shows, in the time range: the activity periods as events; the estimates, marks and speeds behind its cards; and
 * where the oldest data starts.
 */
data class TimelineData(
    val estimates: List<EstimateSpan>,
    val marks: List<TrackMark>,
    /**
     * The start of the oldest loc or estimate inside the range (an estimate kept from before the range counts from the range's start), or
     * null without data.
     */
    val oldestMillis: Long?,
    val points: List<TrackPoint> = emptyList(),
    val periods: List<ActivityPeriod> = emptyList(),
    val speeds: List<SpeedPoint> = emptyList(),
    val maxGap: Duration = Duration.ZERO,
    /** The time range the data is of. */
    val window: TimeWindow = TimeWindow(null, null),
    /** The sorted times of the locs and of the edges of the track points, which a dragged handle snaps to. */
    val snapTimes: LongArray = LongArray(0),
    /** The analysed track all this is of. */
    val track: AnalysedTrack? = null,
)

/** [data] is null until the log has been read the first time. [viewport] is the scroll and zoom, already clamped to the data. */
data class TimelineUiState(
    val filter: TimeFilter,
    val data: TimelineData?,
    val viewport: TimelineViewport,
    /** Where the line of the present is; it moves once a minute. */
    val nowMillis: Long,
    /** Without the activity recognition permission no estimates are recorded. */
    val activityPermissionGranted: Boolean,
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
 * with the scroll and zoom (kept here so they survive a visit to the Map and rotation) and the selection and playhead shared
 * with the Map. The view follows the clock at first and after *Now*; once scrolled, zoomed by hand or sent to a day it stays put.
 */
@Suppress("TooManyFunctions") // one method per action of the screen, plus their helpers
class TimelineViewModel(
    analysis: TrackAnalysis,
    private val settings: SettingsAccess,
    private val prerequisites: LocationPrerequisites,
    private val clock: Clock,
    private val selections: SelectionStore,
    actions: MarkerActions,
    readOnly: Flow<Boolean>,
    compute: CoroutineDispatcher,
) : ViewModel() {
    /** The scroll and zoom as the user left them; [followNow] means that only its zoom counts and the top follows "now". */
    private data class View(val viewport: TimelineViewport, val followNow: Boolean)

    private val view = MutableStateFlow(View(TimelineViewport(clock.millis(), TimelineSpan.DEFAULT_MILLIS), followNow = true))

    /**
     * The "now" of the line and of a following view. It only moves on a [tick] or new data, never during a gesture, so that nothing
     * shifts under a finger.
     */
    private val now = MutableStateFlow(clock.millis())
    private var gesture = false

    /** Moves "now" on; the screen calls this once a minute. Ignored while a finger is down. */
    fun tick() {
        if (!gesture) now.value = clock.millis()
    }

    /** A finger went down on the agenda ([active]) or the last one lifted. */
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

    /** "Now" moves with a new track only: editing marks doesn't shift the agenda. */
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

    /** What goes on screen together, so that no state pairs data with the time range of other data. */
    private data class Content(val time: TimeFilter?, val data: TimelineData?, val day: DaySummary)

    private val date: Flow<LocalDate> = combine(view, loaded, now) { current, shown, shownNow ->
        headerDay(effective(current, shown?.second, shownNow).topMillis, clock.zone)
    }.distinctUntilChanged()

    // The summary of the day is computed again only when the day or the data change.
    private val content: Flow<Content> = combine(date, loaded) { day, shown -> day to shown }
        .distinctUntilChanged { old, new -> old.first == new.first && old.second?.second === new.second?.second }
        .map { (day, shown) ->
            val data = shown?.second
            val summary = daySummary(
                day, clock.zone, data?.points.orEmpty(), data?.periods.orEmpty(), data?.maxGap ?: Duration.ZERO,
            )
            Content(shown?.first?.track?.log?.time, data, summary)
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
                known.time ?: timeFilterOf(currentSettings), known.data, viewport, shownNow, prerequisites.activityRecognitionGranted(),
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
                effective(view.value, null, now.value),
                now.value,
                prerequisites.activityRecognitionGranted(),
                zone = clock.zone,
            ),
        )

    /** The edits of the action sheet. */
    val editing = MarkerEditing(actions, selections, viewModelScope)

    init {
        // *Show in Timeline*: the request is answered once the log has been read, so the clamping knows where the data starts.
        viewModelScope.launch {
            selections.timelineRequest.filterNotNull().collect { timeMillis ->
                val data = loaded.filterNotNull().first().second
                val selection = selections.selection.value
                val from = selection?.startMillis ?: timeMillis
                val to = selection?.endMillis ?: timeMillis
                tick()
                view.value = View(view.value.viewport.showing(from, to, days(data, now.value)), followNow = false)
                selections.timelineShown()
            }
        }
    }

    /** The viewport to show: around [shownNow] when it follows it, else the user's, clamped to the data (the range may have changed). */
    private fun effective(current: View, loaded: TimelineData?, shownNow: Long): TimelineViewport {
        val days = days(loaded, shownNow)
        return if (current.followNow) current.viewport.atNow(shownNow, days) else current.viewport.clamped(days)
    }

    private fun days(loaded: TimelineData?, shownNow: Long) = timelineDays(loaded?.oldestMillis, shownNow, clock.zone)

    /** Drag by [dyPx] on a screen [heightPx] tall (positive is down, towards earlier). */
    fun scrollBy(dyPx: Float, heightPx: Float) = change { it.scrolledBy(dyPx, heightPx, days()) }

    /** Pinch or double-tap by [factor] (above 1 zooms in) around [focalY]. */
    fun zoomBy(factor: Float, focalY: Float, heightPx: Float) =
        change { it.zoomedBy(factor, focalY, heightPx, days()) }

    /** A zoom chip: [spanMillis] on the screen's height, around its middle; a view that follows "now" keeps following it. */
    fun setSpan(spanMillis: Long) = view.update { current ->
        val zoomed = effective(current, data(), now.value).withSpan(spanMillis, days())
        current.copy(viewport = zoomed)
    }

    fun goToNow() {
        now.value = clock.millis()
        view.update { it.copy(followNow = true) }
    }

    /** Shows [date] from its midnight on. */
    fun goToDay(date: LocalDate) {
        view.update { View(it.viewport.copy(topMillis = startOfDay(date, clock.zone)).clamped(days()), followNow = false) }
    }

    fun previousDay() = goToDay(shownDay().minusDays(1))

    fun nextDay() = goToDay(shownDay().plusDays(1))

    private fun shownDay() = headerDay(effective(view.value, data(), now.value).topMillis, clock.zone)

    private fun days() = days(data(), now.value)

    /** Moves the view by hand. One that follows "now" stops doing so, unless it couldn't move. */
    private fun change(transform: (TimelineViewport) -> TimelineViewport) = view.update { current ->
        val before = effective(current, data(), now.value)
        val moved = transform(before)
        View(moved, followNow = current.followNow && moved == before)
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
        val span = (selection.lengthMillis + selection.lengthMillis / 4).coerceIn(TimelineSpan.MIN_MILLIS, TimelineSpan.MAX_MILLIS)
        change { TimelineViewport.around(selection.startMillis, selection.endMillis, span).clamped(days()) }
    }

    /** Asks the Map to show the selection or playhead; the caller switches to it. */
    fun showOnMap() = selections.requestMap(MapRequest.ShowSelection(selections.selection.value, selections.playhead.value))

    /** Asks the Map to show [focus]; the caller switches to it. */
    fun showOnMap(focus: MapFocus) = selections.requestMap(MapRequest.Place(focus))

    /** What the action sheet offers for the selection. */
    fun actionsFor(state: TimelineUiState, selection: Selection): SelectionActions =
        selectionActions(selection, state.readOnly, state.data?.track)

    /** How the tapped [event] can be corrected; null when it can't, as when the track has changed since the tap. */
    fun editsOf(state: TimelineUiState, event: ActivityPeriod): PeriodEdits? =
        state.data?.track?.takeUnless { state.readOnly }?.editsOf(event)

    companion object {
        private const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}

private fun timelineData(track: AnalysedTrack): TimelineData {
    val detection = track.tuning.detection
    val locList = track.log.locs
    val estimates = track.log.estimates
    val points = track.points.map { it.point }
    val shownLocs = countedLocs(locList, detection)
    val snap = LongArray(shownLocs.size + 2 * points.size)
    var n = 0
    shownLocs.forEach { snap[n++] = it.time.toEpochMilli() }
    points.forEach {
        snap[n++] = it.time.toEpochMilli()
        snap[n++] = it.endTime.toEpochMilli()
    }
    snap.sort()
    return TimelineData(
        estimateSpans(estimates, detection.estimateMaxAge),
        trackMarks(track.points),
        oldestMillis(locList, estimates, track.log.window.fromMillis),
        points = points,
        periods = track.periods,
        speeds = speedSeries(shownLocs, detection.maxGap),
        maxGap = detection.maxGap,
        window = track.log.window,
        snapTimes = snap,
        track = track,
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
