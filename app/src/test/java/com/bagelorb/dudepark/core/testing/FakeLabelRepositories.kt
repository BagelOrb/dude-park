package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.data.LabelRepository
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.TimeWindow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** In-memory [LabelRepository] for tests of code that reads labels (the real one is tested on Room). [add] stores a label as given. */
class FakeLabelRepository : LabelRepository {
    private val labels = MutableStateFlow<List<Label>>(emptyList())

    fun add(label: Label) = labels.update { it + label }

    private fun overlapping(window: TimeWindow) = labels.value.filter {
        it.startMillis < (window.toMillis ?: Long.MAX_VALUE) && it.endMillis > (window.fromMillis ?: Long.MIN_VALUE)
    }

    override fun observeBetween(window: TimeWindow): Flow<List<Label>> = labels.map { overlapping(window).sortedBy { it.startMillis } }

    override fun observeCount(): Flow<Int> = labels.map { it.size }

    override fun observeLabelledMillis(): Flow<Long> = labels.map { all -> all.sumOf { it.lengthMillis } }

    override suspend fun count(window: TimeWindow): Int = overlapping(window).size

    override suspend fun readInChunks(window: TimeWindow, chunkSize: Int, consume: suspend (List<Label>) -> Unit) {
        overlapping(window).chunked(chunkSize).forEach { consume(it) }
    }
}

/** In-memory [ParkingMarkRepository]; ids count up from 1. */
class FakeParkingMarkRepository : ParkingMarkRepository {
    private val marks = MutableStateFlow<List<ParkingMark>>(emptyList())

    /** Stores a mark exactly as given, id included. */
    fun addMark(mark: ParkingMark) = marks.update { it + mark }

    private fun inside(window: TimeWindow) = marks.value.filter {
        it.timeMillis >= (window.fromMillis ?: Long.MIN_VALUE) && it.timeMillis < (window.toMillis ?: Long.MAX_VALUE)
    }

    override suspend fun add(timeMillis: Long, latitude: Double, longitude: Double, note: String?): ParkingMark {
        val mark = ParkingMark(marks.value.size + 1L, timeMillis, latitude, longitude, note, createdMillis = 0)
        marks.update { it + mark }
        return mark
    }

    override suspend fun move(id: Long, timeMillis: Long, latitude: Double, longitude: Double): Boolean = change(id) { it.copy(timeMillis = timeMillis, latitude = latitude, longitude = longitude) }

    override suspend fun setNote(id: Long, note: String?): Boolean = change(id) { it.copy(note = note) }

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
