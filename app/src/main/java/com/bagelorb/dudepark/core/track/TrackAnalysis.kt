package com.bagelorb.dudepark.core.track

import com.bagelorb.dudepark.core.data.ParkedPins
import com.bagelorb.dudepark.core.datasource.Current
import com.bagelorb.dudepark.core.datasource.ViewedData
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.detectionSettingsOf
import com.bagelorb.dudepark.core.settings.timeFilterOf
import com.bagelorb.dudepark.domain.detection.FittedBlocks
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
import kotlinx.coroutines.flow.collectLatest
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
    /** The parking marks of the track's window. */
    val parkingMarks: List<ParkingMark>,
    /** Whether there is no loc at all, in any window. */
    val logIsEmpty: Boolean,
)

/** [analyseTrack], or what a test puts in its place. */
typealias Analyse = (TrackLog, Tuning, AnalysedTrack?, FittedBlocks, () -> Unit) -> AnalysedTrack

/**
 * The one route from the viewed log to the screens: the analysed track of the chosen time range, following the log, the settings and
 * an opened export. It runs on [scope] only while someone collects [view], once for all of them, and forgets everything after the
 * last one has left. Another time range, log or setting of the analysis cancels a run that is still going; new rows of the same log wait
 * for its end, and then one run takes them all. A change of the parking marks or other settings runs nothing again. The window of a time
 * range is fixed when it is chosen (or when the first collector arrives), not every minute.
 */
class TrackAnalysis(
    private val data: ViewedData,
    private val clock: Clock,
    scope: CoroutineScope,
    private val pins: ParkedPins,
    private val analyse: Analyse = ::analyseTrack,
) {
    /** What decides which part of which log is read. */
    private data class Query(val source: Any?, val time: TimeFilter, val estimateMaxAge: Duration)

    /** What goes with a track besides its run. */
    private data class Known(val parkingMarks: List<ParkingMark>, val logIsEmpty: Boolean)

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
        val recorded = combine(data.locs.observeBetween(window), estimatesInWindow) { locs, estimates ->
            TrackLog(query.source, query.time, window, locs.sortedBy { it.time }, estimates.sortedBy { it.time })
        }.distinctUntilChanged()
        // Added last, so that a correction leaves the lists the same ones and the track is only classified again.
        val log = combine(recorded, data.classCorrections.observeAll().distinctUntilChanged()) { rows, corrections ->
            rows.copy(corrections = corrections)
        }
        // Settings that ask for another query are for the chain that replaces this one: they start no run here.
        val tuning = data.current
            .filter { queryOf(it) == query }
            .map { tuningOf(it.settings) }
            .distinctUntilChanged()
        var previous: AnalysedTrack? = null // for a change of the classification settings or corrections alone
        val fittedBlocks = FittedBlocks() // for a log that grows
        val track = channelFlow {
            val newestLog = log.stateIn(this)
            tuning.collectLatest { tuning ->
                // collectLatest starts this on the thread that brings the next tuning: let go of it, or nothing could overtake the run.
                yield()
                val context = currentCoroutineContext()
                // A run ends before the next log is taken, the newest by then, so a log that grows can't keep a long run from ending.
                newestLog.collect { log ->
                    send(analyse(log, tuning, previous, fittedBlocks) { context.ensureActive() }.also { previous = it })
                }
            }
        }
        val known = combine(
            data.parkingMarks.observeBetween(window),
            data.locs.observeCount().map { it == 0 },
            ::Known,
        ).distinctUntilChanged()
        // Outside mapLatest, so an edit cancels no run.
        return combine(combine(track, known, ::Pair), data.current, ::Pair)
            .filter { (made, current) -> isConsistent(made.first, current) }
            .map { (made, current) ->
                val (analysed, marks) = made
                TrackView(analysed, current.settings, marks.parkingMarks, marks.logIsEmpty)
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
 * reused while only marks or settings change. A result is only paired with views of the track it was built from.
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
