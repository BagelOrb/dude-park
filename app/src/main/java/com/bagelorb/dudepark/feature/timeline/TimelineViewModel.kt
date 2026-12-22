package com.bagelorb.dudepark.feature.timeline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LocationFixRepository
import com.bagelorb.dudepark.core.labels.SelectionStore
import com.bagelorb.dudepark.core.location.LocationPrerequisites
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.settings.TimeFilter
import com.bagelorb.dudepark.core.settings.timeFilterOf
import com.bagelorb.dudepark.core.settings.toSettingValues
import com.bagelorb.dudepark.domain.detection.DetectionSettings
import com.bagelorb.dudepark.domain.detection.detectTrack
import java.time.Clock
import java.time.Duration
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the Timeline draws, in the time range: the Activity column's bars, the Track column's marks, and where the oldest data starts. */
data class TimelineData(
    val bars: List<EstimateBar>,
    val marks: List<TrackMark>,
    /** The start of the oldest loc or estimate inside the range (an estimate kept from before the range counts from the range's start), or null without data. */
    val oldestMillis: Long?,
    val estimateMaxAge: Duration,
)

/** [data] is null until the log has been read the first time. [viewport] is the scroll and zoom, already clamped to the data. */
data class TimelineUiState(
    val filter: TimeFilter,
    val data: TimelineData?,
    val viewport: TimelineViewport,
    /** Without the activity recognition permission no estimates are recorded. */
    val activityPermissionGranted: Boolean,
)

/**
 * The Timeline: the data of the map's time range (the shared `map.*` settings, in the `DataSource` view) as bars and marks, and the scroll and zoom, which live here
 * so they survive tab switches and rotation. A viewport that is at the top ("now") follows the clock when new data arrives; one that was
 * scrolled away stays put.
 */
class TimelineViewModel(
    private val fixes: LocationFixRepository,
    private val estimates: ActivityEstimateRepository,
    private val settings: SettingsAccess,
    private val prerequisites: LocationPrerequisites,
    private val clock: Clock = Clock.systemDefaultZone(),
    /** Where the Map asks for a moment to be shown; null without one. */
    private val selections: SelectionStore? = null,
) : ViewModel() {
    /** The scroll and zoom as the user left them; [followNow] means the top is "now", whatever the clock says at the next emission. */
    private data class View(val viewport: TimelineViewport, val followNow: Boolean)

    private val view = MutableStateFlow(View(TimelineViewport.initial(clock.millis()), followNow = true))

    /**
     * The one place the Timeline reads the log: the locs and the estimates of [window]. The repositories and settings are those of the
     * `DataSource` (T14), so the tab shows the user's own data or an opened export, as the map does.
     */
    private fun observeLog(window: TimeWindow, estimateMaxAge: Duration): Flow<Pair<List<LocationFix>, List<ActivityEstimate>>> =
        combine(fixes.observeBetween(window), estimates.observeBetween(window, estimateMaxAge)) { fixList, estimateList -> fixList to estimateList }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val data: StateFlow<TimelineData?> = settings.settings
        .map { timeFilterOf(it) to DetectionSettings.from(it).estimateMaxAge }
        .distinctUntilChanged()
        .flatMapLatest { (filter, estimateMaxAge) ->
            val window = filter.window(clock)
            combine(observeLog(window, estimateMaxAge), settings.settings) { (fixList, estimateList), current ->
                val detection = DetectionSettings.from(current)
                val track = detectTrack(
                    fixList, estimateList, detection, current.bool(SettingKeys.MAP_MERGE_STATIONARY), current.bool(SettingKeys.MAP_HIDE_INACCURATE),
                )
                TimelineData(
                    estimateBars(estimateList, estimateMaxAge),
                    trackMarks(track, estimateList, estimateMaxAge),
                    oldestMillis(fixList, estimateList, window.fromMillis),
                    estimateMaxAge,
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

    val uiState: StateFlow<TimelineUiState> = combine(data, view, settings.settings) { loaded, current, currentSettings ->
        TimelineUiState(timeFilterOf(currentSettings), loaded, effective(current, loaded), prerequisites.activityRecognitionGranted())
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        TimelineUiState(timeFilterOf(settings.settings.value), null, view.value.viewport, prerequisites.activityRecognitionGranted()),
    )

    init {
        // *Show in Timeline*: the request is answered once the log has been read, so the clamping knows where the data starts.
        viewModelScope.launch {
            selections?.timelineRequest?.filterNotNull()?.collect { timeMillis ->
                val loaded = data.filterNotNull().first()
                val now = clock.millis()
                val span = view.value.viewport.spanMillis
                view.value = View(TimelineViewport(timeMillis + span / 2, span).clamped(loaded.oldestMillis, now), followNow = false)
                selections.timelineShown()
            }
        }
    }

    /** The viewport to show: at now when it follows it, else the user's, clamped to the data (the range may have changed). */
    private fun effective(current: View, loaded: TimelineData?): TimelineViewport {
        val now = clock.millis()
        return if (current.followNow) current.viewport.copy(topMillis = now) else current.viewport.clamped(loaded?.oldestMillis, now)
    }

    /** Drag by [dyPx] on a screen [heightPx] tall (positive is down, towards now). */
    fun scrollBy(dyPx: Float, heightPx: Float) = change { it.scrolledBy(dyPx, heightPx, data.value?.oldestMillis, clock.millis()) }

    /** Pinch by [factor] (above 1 zooms in) around [focalY]. */
    fun zoomBy(factor: Float, focalY: Float, heightPx: Float) = change { it.zoomedBy(factor, focalY, heightPx, data.value?.oldestMillis, clock.millis()) }

    private fun change(transform: (TimelineViewport) -> TimelineViewport) = view.update { current ->
        val now = clock.millis()
        val moved = transform(effective(current, data.value))
        View(moved, followNow = moved.topMillis >= now)
    }

    /** The same shared `map.timeRange` setting as the map's Filters sheet. */
    fun setTimeFilter(filter: TimeFilter) {
        settings.update(filter.toSettingValues())
    }

    /** Today's date, for the date picker. */
    fun today() = java.time.LocalDate.now(clock)

    companion object {
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        fun factory(
            fixes: LocationFixRepository,
            estimates: ActivityEstimateRepository,
            settings: SettingsAccess,
            prerequisites: LocationPrerequisites,
            clock: Clock = Clock.systemDefaultZone(),
            selections: SelectionStore? = null,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { TimelineViewModel(fixes, estimates, settings, prerequisites, clock, selections) }
        }
    }
}

/** The earliest of the first loc and the first estimate; an estimate kept from before [windowStartMillis] counts from the window's start. */
private fun oldestMillis(fixList: List<LocationFix>, estimateList: List<ActivityEstimate>, windowStartMillis: Long?): Long? {
    val times = fixList.map { it.time.toEpochMilli() } + estimateList.map { maxOf(it.time.toEpochMilli(), windowStartMillis ?: Long.MIN_VALUE) }
    return times.minOrNull()
}
