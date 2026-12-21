package com.bagelorb.dudepark.core.data

import com.bagelorb.dudepark.core.database.LocationFixDao
import com.bagelorb.dudepark.core.database.LocationFixEntity
import com.bagelorb.dudepark.core.database.toEntity
import com.bagelorb.dudepark.core.database.toModel
import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.core.model.TimeWindow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The location log: the single source of truth for stored fixes. */
interface LocationFixRepository {
    suspend fun save(fix: LocationFix)

    /** Every stored fix, oldest first; emits again on each change. */
    fun observeAll(): Flow<List<LocationFix>>

    /** The fixes inside [window] (`from` included, `to` excluded), oldest first; emits again on each change. */
    fun observeBetween(window: TimeWindow): Flow<List<LocationFix>>

    fun observeCount(): Flow<Int>

    /** How many fixes lie inside [window]. */
    suspend fun count(window: TimeWindow): Int

    /**
     * Hands the fixes inside [window] to [consume] in chunks of at most [chunkSize], in the order they were stored (by id), so a
     * reader of a long log holds one chunk at a time.
     */
    suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<LocationFix>) -> Unit)

    /** The fix with the newest time, or null while the log is empty. */
    fun observeLatest(): Flow<LocationFix?>

    /** The earliest fix by time, or null when there are none. */
    fun observeOldest(): Flow<LocationFix?>
}

class RoomLocationFixRepository(private val dao: LocationFixDao) : LocationFixRepository {
    override suspend fun save(fix: LocationFix) = dao.insert(fix.toEntity())

    override fun observeAll(): Flow<List<LocationFix>> = dao.observeAll().map { rows -> rows.map { it.toModel() } }

    override fun observeBetween(window: TimeWindow): Flow<List<LocationFix>> =
        dao.observeBetween(window.fromMillis ?: Long.MIN_VALUE, window.toMillis ?: Long.MAX_VALUE).map { rows -> rows.map { it.toModel() } }

    override fun observeCount(): Flow<Int> = dao.observeCount()

    override suspend fun count(window: TimeWindow): Int = dao.countBetween(window.fromMillis ?: Long.MIN_VALUE, window.toMillis ?: Long.MAX_VALUE)

    override suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<LocationFix>) -> Unit) = readKeysetChunks(
        chunkSize, LocationFixEntity::id,
        { afterId, limit -> dao.page(afterId, window.fromMillis ?: Long.MIN_VALUE, window.toMillis ?: Long.MAX_VALUE, limit) },
        LocationFixEntity::toModel, consume,
    )

    override fun observeLatest(): Flow<LocationFix?> = dao.observeLatest().map { it?.toModel() }

    override fun observeOldest(): Flow<LocationFix?> = dao.observeOldest().map { it?.toModel() }
}
