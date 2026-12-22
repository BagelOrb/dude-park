package com.bagelorb.dudepark.core.datasource

import com.bagelorb.dudepark.core.data.ParkedPins
import com.bagelorb.dudepark.core.model.ParkPin
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** The user's [own] park pins while the own log is viewed. An opened export has none, and while one is open nothing changes mine. */
class ViewedParkPins(private val own: ParkedPins, private val current: StateFlow<Current>) : ParkedPins {
    private val isOwn: Boolean get() = current.value.logKey == null

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeParked(): Flow<List<ParkPin>> = current.map { it.logKey == null }.distinctUntilChanged()
        .flatMapLatest { isOwn -> if (isOwn) own.observeParked() else flowOf(emptyList()) }

    override suspend fun remove(id: Long): Boolean = isOwn && own.remove(id)

    override suspend fun putBack(id: Long): Boolean = isOwn && own.putBack(id)
}
