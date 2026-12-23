package com.bagelorb.dudepark.core.data

import com.bagelorb.dudepark.core.database.LabelDao
import com.bagelorb.dudepark.core.database.LabelEntity
import com.bagelorb.dudepark.core.database.ParkingMarkDao
import com.bagelorb.dudepark.core.database.ParkingMarkEntity
import com.bagelorb.dudepark.core.database.toEntity
import com.bagelorb.dudepark.core.database.toModel
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.TimeWindow
import java.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The labels, to read. They are changed only through the `LabelEditor`, which keeps them non-overlapping. */
interface LabelRepository {
    /** The labels overlapping [window] (not clipped to it), oldest first; emits again on each change. */
    fun observeBetween(window: TimeWindow): Flow<List<Label>>

    fun observeCount(): Flow<Int>

    /** The total length of all labels in millis. */
    fun observeLabelledMillis(): Flow<Long>

    /** How many labels overlap [window]. */
    suspend fun count(window: TimeWindow): Int

    /** Hands the labels overlapping [window] to [consume] in chunks of at most [chunkSize], in id order. */
    suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<Label>) -> Unit)
}

class RoomLabelRepository(private val dao: LabelDao) : LabelRepository {
    override fun observeBetween(window: TimeWindow): Flow<List<Label>> =
        dao.observeOverlapping(window.fromMillis ?: Long.MIN_VALUE, window.toMillis ?: Long.MAX_VALUE)
            .map { rows -> rows.map(LabelEntity::toModel) }

    override fun observeCount(): Flow<Int> = dao.observeCount()

    override fun observeLabelledMillis(): Flow<Long> = dao.observeLabelledMillis()

    override suspend fun count(window: TimeWindow): Int =
        dao.countOverlapping(window.fromMillis ?: Long.MIN_VALUE, window.toMillis ?: Long.MAX_VALUE)

    override suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<Label>) -> Unit) = readKeysetChunks(
        chunkSize, LabelEntity::id,
        { afterId, limit -> dao.page(afterId, window.fromMillis ?: Long.MIN_VALUE, window.toMillis ?: Long.MAX_VALUE, limit) },
        LabelEntity::toModel, consume,
    )
}

/** The parking marks: add, move, set the note, delete, and read by time. */
interface ParkingMarkRepository {
    /** Adds a mark and returns it with its id; null if the marks can't be changed now. */
    suspend fun add(timeMillis: Long, latitude: Double, longitude: Double, note: String?): ParkingMark?

    /** Moves the mark to a new place and time; false if it no longer exists. */
    suspend fun move(id: Long, timeMillis: Long, latitude: Double, longitude: Double): Boolean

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
    override suspend fun add(timeMillis: Long, latitude: Double, longitude: Double, note: String?): ParkingMark {
        val mark = ParkingMark(0, timeMillis, latitude, longitude, note?.takeIf { it.isNotBlank() }, clock.millis())
        return mark.copy(id = dao.insert(mark.toEntity()))
    }

    override suspend fun move(id: Long, timeMillis: Long, latitude: Double, longitude: Double): Boolean {
        val row = dao.get(id) ?: return false
        dao.update(row.copy(timeMillis = timeMillis, lat = latitude, lon = longitude))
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
