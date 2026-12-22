package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.TimeWindow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** In-memory [LocRepository] for tests of code that uses the log (the real one is tested on Room). */
class FakeLocRepository : LocRepository {
    private val locs = MutableStateFlow<List<Loc>>(emptyList())

    val saved: List<Loc> get() = locs.value

    override suspend fun save(loc: Loc) = locs.update { it + loc }

    override fun observeAll(): Flow<List<Loc>> = locs.map { all -> all.sortedBy { it.time } }

    override fun observeBetween(window: TimeWindow): Flow<List<Loc>> = locs.map { all ->
        all.filter { it.time.toEpochMilli() >= (window.fromMillis ?: Long.MIN_VALUE) && it.time.toEpochMilli() < (window.toMillis ?: Long.MAX_VALUE) }
            .sortedBy { it.time }
    }

    override suspend fun count(window: TimeWindow): Int = inside(window).size

    override suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<Loc>) -> Unit) {
        inside(window).chunked(chunkSize).forEach { consume(it) } // in the order saved, like the database's id order
    }

    private fun inside(window: TimeWindow) = locs.value.filter {
        it.time.toEpochMilli() >= (window.fromMillis ?: Long.MIN_VALUE) && it.time.toEpochMilli() < (window.toMillis ?: Long.MAX_VALUE)
    }

    override fun observeCount(): Flow<Int> = locs.map { it.size }

    override fun observeOldest(): Flow<Loc?> = locs.map { all -> all.minByOrNull { it.time } }

    override fun observeLatest(): Flow<Loc?> = locs.map { all -> all.maxByOrNull { it.time } }
}
