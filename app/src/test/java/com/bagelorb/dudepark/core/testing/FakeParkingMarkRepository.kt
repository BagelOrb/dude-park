package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.TimeWindow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** In-memory [ParkingMarkRepository]; ids count up from 1 and are never used again. A mark is made at [now]. */
class FakeParkingMarkRepository(private val now: () -> Long = { 0 }) : ParkingMarkRepository {
    private val marks = MutableStateFlow<List<ParkingMark>>(emptyList())
    private var lastId = 0L

    /** Stores a mark exactly as given, id included. */
    fun addMark(mark: ParkingMark) {
        lastId = maxOf(lastId, mark.id)
        marks.update { it + mark }
    }

    private fun inside(window: TimeWindow) = marks.value.filter {
        it.timeMillis >= (window.fromMillis ?: Long.MIN_VALUE) && it.timeMillis < (window.toMillis ?: Long.MAX_VALUE)
    }

    override suspend fun add(timeMillis: Long, place: LatLon, note: String?): ParkingMark {
        val mark = ParkingMark(++lastId, timeMillis, place.latitude, place.longitude, note, createdMillis = now(), place.accuracyMeters)
        marks.update { it + mark }
        return mark
    }

    override suspend fun restore(mark: ParkingMark): Boolean {
        if (marks.value.any { it.id == mark.id }) return false
        addMark(mark)
        return true
    }

    override suspend fun move(id: Long, timeMillis: Long, place: LatLon): Boolean = change(id) { it.copy(timeMillis = timeMillis, latitude = place.latitude, longitude = place.longitude, accuracyMeters = place.accuracyMeters) }

    override suspend fun setNote(id: Long, note: String?): Boolean = change(id) { it.copy(note = note?.takeIf(String::isNotBlank)) }

    private fun change(id: Long, edit: (ParkingMark) -> ParkingMark): Boolean {
        if (marks.value.none { it.id == id }) return false
        marks.update { all -> all.map { if (it.id == id) edit(it) else it } }
        return true
    }

    override suspend fun delete(id: Long): Boolean {
        if (marks.value.none { it.id == id }) return false
        marks.update { all -> all.filter { it.id != id } }
        return true
    }

    override fun observeBetween(window: TimeWindow): Flow<List<ParkingMark>> = marks.map { inside(window).sortedBy { it.timeMillis } }

    override fun observeCount(): Flow<Int> = marks.map { it.size }

    override suspend fun count(window: TimeWindow): Int = inside(window).size

    override suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<ParkingMark>) -> Unit) {
        inside(window).chunked(chunkSize).forEach { consume(it) }
    }
}
