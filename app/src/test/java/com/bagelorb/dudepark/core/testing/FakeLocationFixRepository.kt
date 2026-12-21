package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.data.LocationFixRepository
import com.bagelorb.dudepark.core.model.LocationFix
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

    override fun observeCount(): Flow<Int> = fixes.map { it.size }

    override fun observeLatest(): Flow<LocationFix?> = fixes.map { all -> all.maxByOrNull { it.time } }
}
