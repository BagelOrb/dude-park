package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.data.ParkingPhotoRepository
import com.bagelorb.dudepark.core.data.Photographed
import com.bagelorb.dudepark.core.model.Picture
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** In-memory [ParkingPhotoRepository]. It knows no parking marks, so it deletes none of theirs. */
class FakeParkingPhotoRepository : ParkingPhotoRepository {
    private val photos = MutableStateFlow<Map<Photographed, Picture>>(emptyMap())
    val stored: Map<Photographed, Picture> get() = photos.value

    override fun observe(of: Photographed): Flow<Picture?> = photos.map { it[of] }

    override fun observePins(): Flow<Set<Long>> = photos.map { all -> all.keys.filterIsInstance<Photographed.Pin>().map { it.id }.toSet() }

    override suspend fun set(of: Photographed, photo: Picture?) = photos.update { if (photo == null) it - of else it + (of to photo) }

    override suspend fun copy(from: Photographed, to: Photographed) = photos.update { all -> all[from]?.let { all + (to to it) } ?: all }

    override suspend fun deleteOfDeletedMarks() = Unit
}
