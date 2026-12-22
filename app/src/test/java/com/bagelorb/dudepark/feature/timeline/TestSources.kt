package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.data.LabelRepository
import com.bagelorb.dudepark.core.labels.LabelActions
import com.bagelorb.dudepark.core.testing.FakeLabelActions
import com.bagelorb.dudepark.core.testing.NoLabels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** [TimelineSources] with, unless given, no labels and everything computed where it is asked for. */
fun testTimelineSources(
    labels: LabelRepository = NoLabels,
    readOnly: Flow<Boolean> = flowOf(false),
    actions: LabelActions = FakeLabelActions(),
) = TimelineSources(labels, readOnly, actions, Dispatchers.Unconfined)
