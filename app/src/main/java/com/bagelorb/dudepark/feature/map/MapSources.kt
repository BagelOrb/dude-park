package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.data.LabelRepository
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.labels.LabelActions
import com.bagelorb.dudepark.core.labels.SelectionStore
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.TimeWindow
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf

/**
 * What the dashboard controls of the Map need besides the log: the labels and parking marks of the view ([labels] and
 * [parkingMarks] are the `DataSource`'s, so an opened export shows the sender's), the selection the tabs share, whether the view is
 * [readOnly], whether the app [isTracking] (for *Follow live*), and the [actions] that edit (null: nothing can be edited). The
 * detection runs on [compute].
 */
class MapSources(
    val labels: LabelRepository = NoLabels,
    val parkingMarks: ParkingMarkRepository = NoParkingMarks,
    val selections: SelectionStore = SelectionStore(),
    val readOnly: Flow<Boolean> = flowOf(false),
    val isTracking: StateFlow<Boolean> = MutableStateFlow(false),
    val actions: LabelActions? = null,
    val compute: CoroutineDispatcher = Dispatchers.Default,
    /** Called at each place a running recompute can be cancelled; tests hold it up there. */
    val onCheckpoint: () -> Unit = {},
)

private object NoLabels : LabelRepository {
    override fun observeBetween(window: TimeWindow): Flow<List<Label>> = flowOf(emptyList())

    override fun observeCount(): Flow<Int> = flowOf(0)

    override fun observeLabelledMillis(): Flow<Long> = flowOf(0L)

    override suspend fun count(window: TimeWindow): Int = 0

    override suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<Label>) -> Unit) = Unit
}

private object NoParkingMarks : ParkingMarkRepository {
    override suspend fun add(timeMillis: Long, latitude: Double, longitude: Double, note: String?): ParkingMark? = null

    override suspend fun move(id: Long, timeMillis: Long, latitude: Double, longitude: Double): Boolean = false

    override suspend fun setNote(id: Long, note: String?): Boolean = false

    override suspend fun delete(id: Long): Boolean = false

    override fun observeBetween(window: TimeWindow): Flow<List<ParkingMark>> = flowOf(emptyList())

    override fun observeCount(): Flow<Int> = flowOf(0)

    override suspend fun count(window: TimeWindow): Int = 0

    override suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<ParkingMark>) -> Unit) = Unit
}
