package com.bagelorb.dudepark.core.track

import com.bagelorb.dudepark.core.data.ParkedPins
import com.bagelorb.dudepark.core.datasource.Current
import com.bagelorb.dudepark.core.datasource.ViewedData
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.detectionSettingsOf
import com.bagelorb.dudepark.core.settings.timeFilterOf
import com.bagelorb.dudepark.domain.labels.Stretch
import com.bagelorb.dudepark.domain.labels.disagreements
import java.time.Clock
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.yield

/** One consistent moment of the viewed data: [settings] ask for exactly this [track]. */
data class TrackView(
    val track: AnalysedTrack,
    val settings: Settings,
    /** The labels and parking marks of the track's window. */
    val labels: List<Label>,
    val parkingMarks: List<ParkingMark>,
    /** The labelled stretches where detection says another class, oldest first. */
    val disagreements: List<Stretch>,
    /** Whether there is no loc at all, in any window. */
    val logIsEmpty: Boolean,
)

/**
 * The one route from the viewed log to the screens: the analysed track of the chosen time range, following the log, the settings and
 * an opened export. It runs on [scope] only while someone collects [view], once for all of them, and forgets everything after the
 * last one has left. A newer input cancels a run that is still going; a change of the labels, parking marks or other settings runs
 * nothing again. The window of a time range is fixed when it is chosen (or when the first collector arrives), not every minute.
 */
class TrackAnalysis(
    private val data: ViewedData,
    private val clock: Clock,
    scope: CoroutineScope,
    private val pins: ParkedPins,
    private val analyse: (TrackLog, Tuning, () -> Unit) -> AnalysedTrack = ::analyseTrack,
) {
    /** What decides which part of which log is read. */
    private data class Query(val source: Any?, val time: TimeFilter, val estimateMaxAge: Duration)

    private data class Truth(val labels: List<Label>, val parkingMarks: List<ParkingMark>, val logIsEmpty: Boolean)

    private data class Judged(val track: AnalysedTrack, val truth: Truth, val disagreements: List<Stretch>)

    /** Whose log is viewed now (null: my own); [view] can still be of the one before. */
    val currentLog: Any? get() = data.current.value.logKey

    /** The park pins, of whatever time. They wait for no run: a long one must not hold them back. */
    val parkPins: Flow<List<ParkPin>> get() = pins.observeParked()

    /** Null until the first run is done. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val view: StateFlow<TrackView?> = data.current
        .map(::queryOf)
        .distinctUntilChanged()
        .flatMapLatest(::views)
        .stateIn(scope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 0, replayExpirationMillis = 0), null)

    private fun queryOf(current: Current) =
        Query(current.logKey, timeFilterOf(current.settings), detectionSettingsOf(current.settings).estimateMaxAge)

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun views(query: Query): Flow<TrackView> {
        val window = query.time.window(clock)
        val estimatesInWindow = data.estimates.observeBetween(window, query.estimateMaxAge)
        val log = combine(data.locs.observeBetween(window), estimatesInWindow) { locs, estimates ->
            TrackLog(query.source, query.time, window, locs.sortedBy { it.time }, estimates.sortedBy { it.time })
        }.distinctUntilChanged()
        // Settings that ask for another query are for the chain that replaces this one: they start no run here.
        val tuning = data.current
            .filter { queryOf(it) == query }
            .map { tuningOf(it.settings) }
            .distinctUntilChanged()
        val track = combine(log, tuning, ::Pair).mapLatest { (log, tuning) ->
            // mapLatest starts this on the thread that brings the next input: let go of it, or nothing could overtake the run.
            yield()
            val context = currentCoroutineContext()
            analyse(log, tuning) { context.ensureActive() }
        }
        val truth = combine(
            data.labels.observeBetween(window),
            data.parkingMarks.observeBetween(window),
            data.locs.observeCount().map { it == 0 },
            ::Truth,
        ).distinctUntilChanged()
        // Outside mapLatest, so an edit cancels no run.
        val judged = combine(track, truth) { analysed, known -> Judged(analysed, known, disagreements(known.labels, analysed.spans)) }
        return combine(judged, data.current, ::Pair)
            .filter { (made, current) -> isConsistent(made.track, current) }
            .map { (made, current) ->
                val (analysed, known, disagreeing) = made
                TrackView(analysed, current.settings, known.labels, known.parkingMarks, disagreeing, known.logIsEmpty)
            }
    }

    /**
     * New settings, or another log, arrive before the track they ask for: such a pair is held back. So is a pair of a log that is no
     * longer the viewed one: rows of the next log can reach a chain of this one before [current] does.
     */
    private fun isConsistent(track: AnalysedTrack, current: Current): Boolean =
        track.tuning == tuningOf(current.settings) &&
            track.log.time == timeFilterOf(current.settings) &&
            track.log.source == current.logKey &&
            current.logKey == data.current.value.logKey
}

/**
 * A screen's own data per track, built by [build] once for each new track (cancelling a build that a newer track overtakes) and
 * reused while only labels or settings change. A result is only paired with views of the track it was built from.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun <T> Flow<TrackView>.withTrackData(build: suspend (AnalysedTrack) -> T): Flow<Pair<TrackView, T>> = channelFlow {
    val views = this@withTrackData.stateIn(this)
    val built = views.map { it.track }.distinctUntilChanged().mapLatest {
        yield() // as for the analysis: a build that doesn't suspend must still be overtaken
        it to build(it)
    }
    combine(views, built) { view, (track, data) -> if (view.track === track) view to data else null }
        .filterNotNull()
        .collect { send(it) }
}
