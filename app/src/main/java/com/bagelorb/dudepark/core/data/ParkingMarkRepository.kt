package com.bagelorb.dudepark.core.data

import com.bagelorb.dudepark.core.database.ParkingMarkDao
import com.bagelorb.dudepark.core.database.ParkingMarkEntity
import com.bagelorb.dudepark.core.database.toEntity
import com.bagelorb.dudepark.core.database.toModel
import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.TimeWindow
import java.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The parking marks: add, move, set the note, delete, and read by time. */
interface ParkingMarkRepository {
    /** Adds a mark and returns it with its id; null if the marks can't be changed now. */
    suspend fun add(timeMillis: Long, place: LatLon, note: String?): ParkingMark?

    /** Puts a deleted [mark] back exactly as it was, its id and when it was made included; false if it wasn't put back. */
    suspend fun restore(mark: ParkingMark): Boolean

    /** Moves the mark to a new place and time; false if it no longer exists. */
    suspend fun move(id: Long, timeMillis: Long, place: LatLon): Boolean

    suspend fun setNote(id: Long, note: String?): Boolean

    /** False if the mark wasn't deleted. */
    suspend fun delete(id: Long): Boolean

    /** The marks with a time inside [window], oldest first; emits again on each change. */
    fun observeBetween(window: TimeWindow): Flow<List<ParkingMark>>

    fun observeCount(): Flow<Int>

    suspend fun count(window: TimeWindow): Int

    suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<ParkingMark>) -> Unit)
}

class RoomParkingMarkRepository(private val dao: ParkingMarkDao, private val clock: Clock) : ParkingMarkRepository {
    override suspend fun add(timeMillis: Long, place: LatLon, note: String?): ParkingMark {
        val mark = ParkingMark(
            0, timeMillis, place.latitude, place.longitude, note?.takeIf { it.isNotBlank() }, clock.millis(), place.accuracyMeters,
        )
        return mark.copy(id = dao.insert(mark.toEntity()))
    }

    override suspend fun restore(mark: ParkingMark): Boolean {
        if (dao.get(mark.id) != null) return false
        dao.insert(mark.toEntity())
        return true
    }

    override suspend fun move(id: Long, timeMillis: Long, place: LatLon): Boolean {
        val row = dao.get(id) ?: return false
        dao.update(row.copy(timeMillis = timeMillis, lat = place.latitude, lon = place.longitude, accuracyMeters = place.accuracyMeters))
        return true
    }

    override suspend fun setNote(id: Long, note: String?): Boolean {
        val row = dao.get(id) ?: return false
        dao.update(row.copy(note = note?.takeIf { it.isNotBlank() }))
        return true
    }

    override suspend fun delete(id: Long): Boolean = dao.delete(id) > 0

    override fun observeBetween(window: TimeWindow): Flow<List<ParkingMark>> =
        dao.observeBetween(window.fromMillis ?: Long.MIN_VALUE, window.toMillis ?: Long.MAX_VALUE)
            .map { rows -> rows.map(ParkingMarkEntity::toModel) }

    override fun observeCount(): Flow<Int> = dao.observeCount()

    override suspend fun count(window: TimeWindow): Int =
        dao.countBetween(window.fromMillis ?: Long.MIN_VALUE, window.toMillis ?: Long.MAX_VALUE)

    override suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<ParkingMark>) -> Unit) = readKeysetChunks(
        chunkSize, ParkingMarkEntity::id,
        { afterId, limit -> dao.page(afterId, window.fromMillis ?: Long.MIN_VALUE, window.toMillis ?: Long.MAX_VALUE, limit) },
        ParkingMarkEntity::toModel, consume,
    )
}
