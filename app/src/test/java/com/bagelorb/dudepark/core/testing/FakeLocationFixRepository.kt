package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.data.LocationFixRepository
import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.core.model.TimeWindow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** In-memory [LocationFixRepository] for tests of code that uses the log (the real one is tested on Room). */
class FakeLocationFixRepository : LocationFixRepository {
    private val fixes = MutableStateFlow<List<LocationFix>>(emptyList())

    val saved: List<LocationFix> get() = fixes.value

    override suspend fun save(fix: LocationFix) = fixes.update { it + fix }

    override fun observeAll(): Flow<List<LocationFix>> = fixes.map { all -> all.sortedBy { it.time } }

    override fun observeBetween(window: TimeWindow): Flow<List<LocationFix>> = fixes.map { all ->
        all.filter { it.time.toEpochMilli() >= (window.fromMillis ?: Long.MIN_VALUE) && it.time.toEpochMilli() < (window.toMillis ?: Long.MAX_VALUE) }
            .sortedBy { it.time }
    }

    override suspend fun count(window: TimeWindow): Int = inside(window).size

    override suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<LocationFix>) -> Unit) {
        inside(window).chunked(chunkSize).forEach { consume(it) } // in the order saved, like the database's id order
    }

    private fun inside(window: TimeWindow) = fixes.value.filter {
        it.time.toEpochMilli() >= (window.fromMillis ?: Long.MIN_VALUE) && it.time.toEpochMilli() < (window.toMillis ?: Long.MAX_VALUE)
    }

    override fun observeCount(): Flow<Int> = fixes.map { it.size }

    override fun observeOldest(): Flow<LocationFix?> = fixes.map { all -> all.minByOrNull { it.time } }

    override fun observeLatest(): Flow<LocationFix?> = fixes.map { all -> all.maxByOrNull { it.time } }
}
