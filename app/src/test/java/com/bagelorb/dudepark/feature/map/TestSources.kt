package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LabelRepository
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.data.ParkedPins
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.labels.LabelActions
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.selection.SelectionStore
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.testing.FakeLabelActions
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.NoLabels
import com.bagelorb.dudepark.core.testing.NoParkingMarks
import com.bagelorb.dudepark.core.testing.analysedTrackOf
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import com.bagelorb.dudepark.core.testing.testTrackAnalysis
import com.bagelorb.dudepark.core.testing.testViewedData
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Clock
import java.time.Duration
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf

/**
 * A [MapViewModel] with, unless given, no labels or parking marks, and everything computed where it is asked for: a computation left
 * on a background thread would resume on the main dispatcher after a test has reset it, and fail a later test.
 */
fun testMapViewModel(
    locs: LocRepository,
    estimates: ActivityEstimateRepository,
    settings: SettingsAccess,
    clock: Clock,
    labels: LabelRepository = NoLabels,
    parkingMarks: ParkingMarkRepository = NoParkingMarks,
    selections: SelectionStore = SelectionStore(),
    readOnly: Flow<Boolean> = flowOf(false),
    isTracking: StateFlow<Boolean> = MutableStateFlow(false),
    actions: LabelActions = FakeLabelActions(),
    compute: CoroutineDispatcher = Dispatchers.Unconfined,
    parkPins: ParkedPins = FakeParkPinRepository(),
) = MapViewModel(
    testTrackAnalysis(testViewedData(locs, estimates, settings, labels, parkingMarks), clock, parkPins = parkPins),
    settings,
    selections,
    actions,
    readOnly,
    isTracking,
    clock,
    compute,
)

/** The features of a hand-made track, analysed as the app would. */
fun buildMapFeatures(
    points: List<TrackPoint>,
    estimates: List<ActivityEstimate> = emptyList(),
    estimateMaxAge: Duration,
    maxGap: Duration,
    checkCancelled: () -> Unit = {},
): MapFeatures = buildMapFeatures(analysedTrackOf(points, estimates, estimateMaxAge, maxGap), checkCancelled)

/** A detection slider released where it shows [value]. */
fun MapViewModel.releaseSlider(key: String, value: Number) {
    val slider = detectionSliders(testSettingsSpec).single { it.def.key == key }
    setDetection(slider, slider.position(value.toDouble()))
}
