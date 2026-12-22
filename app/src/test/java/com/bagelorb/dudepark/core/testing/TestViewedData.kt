package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LabelRepository
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

/** The user's own data, from the given repositories. */
fun testViewedData(
    locs: LocRepository = FakeLocRepository(),
    estimates: ActivityEstimateRepository = FakeActivityEstimateRepository(),
    settings: SettingsAccess = testSettingsRepository(),
    labels: LabelRepository = NoLabels,
    parkingMarks: ParkingMarkRepository = NoParkingMarks,
): ViewedData = object : ViewedData {
    override val locs = locs
    override val estimates = estimates
    override val labels = labels
    override val parkingMarks = parkingMarks
    override val settings = settings
    override val readOnly: Flow<Boolean> = flowOf(false)
    override val logKey = MutableStateFlow<Any?>(null)
}

/**
 * A [TrackAnalysis] that computes where it is asked to: a run left on a background thread would resume on the main dispatcher after a
 * test has reset it, and fail a later test.
 */
fun testTrackAnalysis(
    data: ViewedData,
    clock: Clock,
    scope: CoroutineScope = CoroutineScope(Dispatchers.Unconfined),
    analyse: (TrackLog, Tuning, () -> Unit) -> AnalysedTrack = ::analyseTrack,
) = TrackAnalysis(data, clock, scope, analyse)
