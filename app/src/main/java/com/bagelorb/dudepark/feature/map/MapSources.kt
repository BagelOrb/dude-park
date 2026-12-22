package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.data.LabelRepository
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.labels.LabelActions
import com.bagelorb.dudepark.core.selection.SelectionStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * What the dashboard controls of the Map need besides the log: the labels and parking marks of the view ([labels] and
 * [parkingMarks] are the `DataSource`'s, so an opened export shows the sender's), the selection the tabs share, whether the view is
 * [readOnly], whether the app [isTracking] (for *Follow live*), and the [actions] that edit. The
 * detection runs on [compute].
 */
class MapSources(
    val labels: LabelRepository,
    val parkingMarks: ParkingMarkRepository,
    val selections: SelectionStore,
    val readOnly: Flow<Boolean>,
    val isTracking: StateFlow<Boolean>,
    val actions: LabelActions,
    val compute: CoroutineDispatcher,
    /** Called at each place a running recompute can be cancelled; tests hold it up there. */
    val onCheckpoint: () -> Unit = {},
)
