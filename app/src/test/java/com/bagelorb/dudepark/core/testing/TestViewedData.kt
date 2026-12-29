package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.ClassCorrectionRepository
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.data.ParkedPins
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.datasource.Current
import com.bagelorb.dudepark.core.datasource.ViewedData
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.track.AnalysedTrack
import com.bagelorb.dudepark.core.track.TrackAnalysis
import com.bagelorb.dudepark.core.track.TrackLog
import com.bagelorb.dudepark.core.track.Tuning
import com.bagelorb.dudepark.core.track.analyseTrack
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** The state flow [transform] makes of this one, without a scope to keep it in. */
@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
private fun <T, R> StateFlow<T>.mapState(transform: (T) -> R): StateFlow<R> = object : StateFlow<R> {
    override val value: R get() = transform(this@mapState.value)
    override val replayCache: List<R> get() = listOf(value)

    override suspend fun collect(collector: FlowCollector<R>): Nothing {
        this@mapState.map(transform).distinctUntilChanged().collect(collector)
        error("A StateFlow never completes")
    }
}

/** The user's own data, from the given repositories. */
fun testViewedData(
    locs: LocRepository = FakeLocRepository(),
    estimates: ActivityEstimateRepository = FakeActivityEstimateRepository(),
    settings: SettingsAccess = testSettingsRepository(),
    parkingMarks: ParkingMarkRepository = NoParkingMarks,
    classCorrections: ClassCorrectionRepository = FakeClassCorrectionRepository(),
): ViewedData = object : ViewedData {
    override val locs = locs
    override val estimates = estimates
    override val parkingMarks = parkingMarks
    override val classCorrections = classCorrections
    override val settings = settings
    override val readOnly: Flow<Boolean> = flowOf(false)
    override val current: StateFlow<Current> = settings.settings.mapState { Current(null, it) }
}

/**
 * A [TrackAnalysis] that computes where it is asked to: a run left on a background thread would resume on the main dispatcher after a
 * test has reset it, and fail a later test.
 */
fun testTrackAnalysis(
    data: ViewedData,
    clock: Clock,
    scope: CoroutineScope = CoroutineScope(Dispatchers.Unconfined),
    parkPins: ParkedPins = FakeParkPinRepository(),
    analyse: (TrackLog, Tuning, AnalysedTrack?, () -> Unit) -> AnalysedTrack = ::analyseTrack,
) = TrackAnalysis(data, clock, scope, parkPins, analyse)
