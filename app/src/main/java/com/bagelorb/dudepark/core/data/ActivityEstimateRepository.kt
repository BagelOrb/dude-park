package com.bagelorb.dudepark.core.data

import com.bagelorb.dudepark.core.database.ActivityEstimateDao
import com.bagelorb.dudepark.core.database.ActivityEstimateEntity
import com.bagelorb.dudepark.core.database.toEntity
import com.bagelorb.dudepark.core.database.toModel
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.TimeWindow
import java.time.Duration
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
     * The estimates that can belong to the locs inside [window]: from [maxAge] before its start (so the first loc still
     * gets its estimate) up to its end (excluded), oldest first; emits again on each change.
     */
    fun observeBetween(window: TimeWindow, maxAge: Duration): Flow<List<ActivityEstimate>>

    fun observeCount(): Flow<Int>

    /** How many estimates lie inside [window] (`from` included, `to` excluded). */
    suspend fun count(window: TimeWindow): Int

    /** Hands the estimates inside [window] to [consume] in chunks of at most [chunkSize], in the order they were stored (by id). */
    suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<ActivityEstimate>) -> Unit)
}

class RoomActivityEstimateRepository(private val dao: ActivityEstimateDao) : ActivityEstimateRepository {
    override suspend fun save(estimate: ActivityEstimate) = dao.insert(estimate.toEntity())

    override fun observeLatest(): Flow<ActivityEstimate?> = dao.observeLatest().map { it?.toModel() }

    override fun observeAll(): Flow<List<ActivityEstimate>> = dao.observeAll().map { rows -> rows.map { it.toModel() } }

    override fun observeBetween(window: TimeWindow, maxAge: Duration): Flow<List<ActivityEstimate>> {
        val from = window.fromMillis?.let { maxOf(it, Long.MIN_VALUE + maxAge.toMillis()) - maxAge.toMillis() } ?: Long.MIN_VALUE
        return dao.observeBetween(from, window.toMillis ?: Long.MAX_VALUE).map { rows -> rows.map { it.toModel() } }
    }

    override fun observeCount(): Flow<Int> = dao.observeCount()

    override suspend fun count(window: TimeWindow): Int =
        dao.countBetween(window.fromMillis ?: Long.MIN_VALUE, window.toMillis ?: Long.MAX_VALUE)

    override suspend fun readInChunks(
        window: TimeWindow,
        chunkSize: Int,
        consume: suspend (List<ActivityEstimate>) -> Unit,
    ) = readKeysetChunks(
        chunkSize, ActivityEstimateEntity::id,
        { afterId, limit -> dao.page(afterId, window.fromMillis ?: Long.MIN_VALUE, window.toMillis ?: Long.MAX_VALUE, limit) },
        ActivityEstimateEntity::toModel, consume,
    )
}
