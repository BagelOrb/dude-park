package com.bagelorb.dudepark.core.data

import com.bagelorb.dudepark.core.database.LocDao
import com.bagelorb.dudepark.core.database.LocEntity
import com.bagelorb.dudepark.core.database.toEntity
import com.bagelorb.dudepark.core.database.toModel
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.TimeWindow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The location log: the single source of truth for stored locs. */
interface LocRepository {
    suspend fun save(loc: Loc)

    /** Every stored loc, oldest first; emits again on each change. */
    fun observeAll(): Flow<List<Loc>>

    /** The locs inside [window] (`from` included, `to` excluded), oldest first; emits again on each change. */
    fun observeBetween(window: TimeWindow): Flow<List<Loc>>

    fun observeCount(): Flow<Int>

    /** How many locs lie inside [window]. */
    suspend fun count(window: TimeWindow): Int

    /**
     * Hands the locs inside [window] to [consume] in chunks of at most [chunkSize], in the order they were stored (by id), so a
     * reader of a long log holds one chunk at a time.
     */
    suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<Loc>) -> Unit)

    /** The loc with the newest time, or null while the log is empty. */
    fun observeLatest(): Flow<Loc?>

    /** The earliest loc by time, or null when there are none. */
    fun observeOldest(): Flow<Loc?>
}

class RoomLocRepository(private val dao: LocDao) : LocRepository {
    override suspend fun save(loc: Loc) = dao.insert(loc.toEntity())

    override fun observeAll(): Flow<List<Loc>> = dao.observeAll().map { rows -> rows.map { it.toModel() } }

    override fun observeBetween(window: TimeWindow): Flow<List<Loc>> =
        dao.observeBetween(window.fromMillis ?: Long.MIN_VALUE, window.toMillis ?: Long.MAX_VALUE).map { rows -> rows.map { it.toModel() } }

    override fun observeCount(): Flow<Int> = dao.observeCount()

    override suspend fun count(window: TimeWindow): Int =
        dao.countBetween(window.fromMillis ?: Long.MIN_VALUE, window.toMillis ?: Long.MAX_VALUE)

    override suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<Loc>) -> Unit) = readKeysetChunks(
        chunkSize, LocEntity::id,
        { afterId, limit -> dao.page(afterId, window.fromMillis ?: Long.MIN_VALUE, window.toMillis ?: Long.MAX_VALUE, limit) },
        LocEntity::toModel, consume,
    )

    override fun observeLatest(): Flow<Loc?> = dao.observeLatest().map { it?.toModel() }

    override fun observeOldest(): Flow<Loc?> = dao.observeOldest().map { it?.toModel() }
}
