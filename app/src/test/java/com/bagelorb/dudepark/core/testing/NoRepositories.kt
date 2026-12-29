package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.TimeWindow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** No parking marks, and none can be added. */
object NoParkingMarks : ParkingMarkRepository {
    override suspend fun add(timeMillis: Long, place: LatLon, note: String?): ParkingMark? = null

    override suspend fun restore(mark: ParkingMark): Boolean = false

    override suspend fun move(id: Long, timeMillis: Long, place: LatLon): Boolean = false

    override suspend fun setNote(id: Long, note: String?): Boolean = false

    override suspend fun delete(id: Long): Boolean = false

    override fun observeBetween(window: TimeWindow): Flow<List<ParkingMark>> = flowOf(emptyList())

    override fun observeCount(): Flow<Int> = flowOf(0)

    override suspend fun count(window: TimeWindow): Int = 0

    override suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<ParkingMark>) -> Unit) = Unit
}
