package com.bagelorb.dudepark.core.data

import com.bagelorb.dudepark.core.database.ActivityEstimateDao
import com.bagelorb.dudepark.core.database.toEntity
import com.bagelorb.dudepark.core.database.toModel
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.MAX_ESTIMATE_AGE
import com.bagelorb.dudepark.core.model.TimeWindow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The activity estimate log: the single source of truth for stored estimates. */
interface ActivityEstimateRepository {
    suspend fun save(estimate: ActivityEstimate)

    /** The estimate with the newest time, or null while none is stored. */
    fun observeLatest(): Flow<ActivityEstimate?>

    /** Every stored estimate, oldest first; emits again on each change. */
    fun observeAll(): Flow<List<ActivityEstimate>>

    /**
     * The estimates that can belong to the fixes inside [window]: from [MAX_ESTIMATE_AGE] before its start (so the first fix still
     * gets its estimate) up to its end (excluded), oldest first; emits again on each change.
     */
    fun observeBetween(window: TimeWindow): Flow<List<ActivityEstimate>>

    fun observeCount(): Flow<Int>
}

class RoomActivityEstimateRepository(private val dao: ActivityEstimateDao) : ActivityEstimateRepository {
    override suspend fun save(estimate: ActivityEstimate) = dao.insert(estimate.toEntity())

    override fun observeLatest(): Flow<ActivityEstimate?> = dao.observeLatest().map { it?.toModel() }

    override fun observeAll(): Flow<List<ActivityEstimate>> = dao.observeAll().map { rows -> rows.map { it.toModel() } }

    override fun observeBetween(window: TimeWindow): Flow<List<ActivityEstimate>> {
        val from = window.fromMillis?.let { maxOf(it, Long.MIN_VALUE + MAX_ESTIMATE_AGE.toMillis()) - MAX_ESTIMATE_AGE.toMillis() } ?: Long.MIN_VALUE
        return dao.observeBetween(from, window.toMillis ?: Long.MAX_VALUE).map { rows -> rows.map { it.toModel() } }
    }

    override fun observeCount(): Flow<Int> = dao.observeCount()
}
