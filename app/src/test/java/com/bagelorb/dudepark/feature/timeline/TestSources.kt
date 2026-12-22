package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LabelRepository
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.labels.LabelActions
import com.bagelorb.dudepark.core.location.LocationPrerequisites
import com.bagelorb.dudepark.core.selection.SelectionStore
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.testing.FakeLabelActions
import com.bagelorb.dudepark.core.testing.NoLabels
import com.bagelorb.dudepark.core.testing.testTrackAnalysis
import com.bagelorb.dudepark.core.testing.testViewedData
import java.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** A [TimelineViewModel] with, unless given, no labels and everything computed where it is asked for. */
fun testTimelineViewModel(
    locs: LocRepository,
    estimates: ActivityEstimateRepository,
    settings: SettingsAccess,
    prerequisites: LocationPrerequisites,
    clock: Clock,
    selections: SelectionStore = SelectionStore(),
    labels: LabelRepository = NoLabels,
    readOnly: Flow<Boolean> = flowOf(false),
    actions: LabelActions = FakeLabelActions(),
) = TimelineViewModel(
    testTrackAnalysis(testViewedData(locs, estimates, settings, labels), clock),
    settings,
    prerequisites,
    clock,
    selections,
    actions,
    readOnly,
    Dispatchers.Unconfined,
)
