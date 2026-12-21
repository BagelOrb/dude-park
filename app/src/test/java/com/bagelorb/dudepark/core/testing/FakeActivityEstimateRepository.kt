package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.TimeWindow
import java.time.Duration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** In-memory [ActivityEstimateRepository] for tests of code that uses the log (the real one is tested on Room). */
class FakeActivityEstimateRepository : ActivityEstimateRepository {
    private val estimates = MutableStateFlow<List<ActivityEstimate>>(emptyList())

    val saved: List<ActivityEstimate> get() = estimates.value

    override suspend fun save(estimate: ActivityEstimate) = estimates.update { it + estimate }

    override fun observeLatest(): Flow<ActivityEstimate?> = estimates.map { all -> all.maxByOrNull { it.time } }

    override fun observeAll(): Flow<List<ActivityEstimate>> = estimates.map { all -> all.sortedBy { it.time } }

    override fun observeBetween(window: TimeWindow, maxAge: Duration): Flow<List<ActivityEstimate>> = estimates.map { all ->
        val from = window.fromMillis?.let { it - maxAge.toMillis() } ?: Long.MIN_VALUE
        all.filter { it.time.toEpochMilli() >= from && it.time.toEpochMilli() < (window.toMillis ?: Long.MAX_VALUE) }.sortedBy { it.time }
    }

    override suspend fun count(window: TimeWindow): Int = inside(window).size

    override suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<ActivityEstimate>) -> Unit) {
        inside(window).chunked(chunkSize).forEach { consume(it) } // in the order saved, like the database's id order
    }

    private fun inside(window: TimeWindow) = estimates.value.filter {
        it.time.toEpochMilli() >= (window.fromMillis ?: Long.MIN_VALUE) && it.time.toEpochMilli() < (window.toMillis ?: Long.MAX_VALUE)
    }

    override fun observeCount(): Flow<Int> = estimates.map { it.size }
}
