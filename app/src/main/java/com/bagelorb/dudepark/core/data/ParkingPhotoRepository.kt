package com.bagelorb.dudepark.core.data

import com.bagelorb.dudepark.core.database.SpotPhotoDao
import com.bagelorb.dudepark.core.database.SpotPhotoEntity
import com.bagelorb.dudepark.core.model.Picture
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Which parking a photo is of: a park pin or a parking mark, by its id. */
sealed interface Photographed {
    data class Pin(val id: Long) : Photographed

    data class Mark(val id: Long) : Photographed
}

/** The photos of how something was parked, one per parking at most. They are large, so only the one asked for is read. */
interface ParkingPhotoRepository {
    /** Null while there is none; emits again on each change. */
    fun observe(of: Photographed): Flow<Picture?>

    /** The ids of the park pins with a photo; emits again on each change. */
    fun observePins(): Flow<Set<Long>>

    /** Stores [photo] in place of the one there was; null takes it away. */
    suspend fun set(of: Photographed, photo: Picture?)

    /** [to] gets the photo of [from] too, if that has one. */
    suspend fun copy(from: Photographed, to: Photographed)

    /** Deletes the photos of parking marks that are deleted: until then a mark can come back with its photo. */
    suspend fun deleteOfDeletedMarks()
}

class RoomParkingPhotoRepository(private val dao: SpotPhotoDao) : ParkingPhotoRepository {
    override fun observe(of: Photographed): Flow<Picture?> =
        dao.observe(kindOf(of), idOf(of)).map { it?.let(::Picture) }.distinctUntilChanged()

    override fun observePins(): Flow<Set<Long>> = dao.observeIds(SpotPhotoEntity.PIN).map { it.toSet() }.distinctUntilChanged()

    override suspend fun set(of: Photographed, photo: Picture?) {
        if (photo == null) dao.delete(kindOf(of), idOf(of)) else dao.put(SpotPhotoEntity(kindOf(of), idOf(of), photo.jpeg))
    }

    override suspend fun copy(from: Photographed, to: Photographed) {
        dao.get(kindOf(from), idOf(from))?.let { set(to, Picture(it)) }
    }

    override suspend fun deleteOfDeletedMarks() = dao.deleteOfDeletedMarks()

    private fun kindOf(of: Photographed) = when (of) {
        is Photographed.Pin -> SpotPhotoEntity.PIN
        is Photographed.Mark -> SpotPhotoEntity.MARK
    }

    private fun idOf(of: Photographed) = when (of) {
        is Photographed.Pin -> of.id
        is Photographed.Mark -> of.id
    }
}
