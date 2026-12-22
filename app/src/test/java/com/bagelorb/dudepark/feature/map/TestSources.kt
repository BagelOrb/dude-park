package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.data.LabelRepository
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.labels.LabelActions
import com.bagelorb.dudepark.core.selection.SelectionStore
import com.bagelorb.dudepark.core.testing.FakeLabelActions
import com.bagelorb.dudepark.core.testing.NoLabels
import com.bagelorb.dudepark.core.testing.NoParkingMarks
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf

/**
 * [MapSources] with, unless given, no labels or parking marks, and the detection computed where it is asked for: a computation left
 * on a background thread would resume on the main dispatcher after a test has reset it, and fail a later test.
 */
fun testMapSources(
    labels: LabelRepository = NoLabels,
    parkingMarks: ParkingMarkRepository = NoParkingMarks,
    selections: SelectionStore = SelectionStore(),
    readOnly: Flow<Boolean> = flowOf(false),
    isTracking: StateFlow<Boolean> = MutableStateFlow(false),
    actions: LabelActions = FakeLabelActions(),
    compute: CoroutineDispatcher = Dispatchers.Unconfined,
    onCheckpoint: () -> Unit = {},
) = MapSources(labels, parkingMarks, selections, readOnly, isTracking, actions, compute, onCheckpoint)
