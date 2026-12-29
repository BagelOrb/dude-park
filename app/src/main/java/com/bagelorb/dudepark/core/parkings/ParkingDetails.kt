package com.bagelorb.dudepark.core.parkings

import com.bagelorb.dudepark.core.data.ParkPinRepository
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.data.ParkingPhotoRepository
import com.bagelorb.dudepark.core.data.Photographed
import com.bagelorb.dudepark.core.model.Picture
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.toLatLon
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * What the user adds to one parking: exactly where it is, a note and a photo. It belongs to the pin or the mark, so a next trip leaves it
 * in the history. The end of a ride isn't stored, so nothing can be added to it. [afterEdit] is told about every change, so it can back the
 * database up.
 */
class ParkingDetails(
    private val parkPins: ParkPinRepository,
    private val parkingMarks: ParkingMarkRepository,
    private val photos: ParkingPhotoRepository,
    private val afterEdit: () -> Unit,
) {
    /** One at a time and in order, or a note could end up as it was a letter ago. */
    private val editing = Mutex()

    fun photo(source: ParkingSource): Flow<Picture?> = photographed(source)?.let { photos.observe(it) } ?: flowOf(null)

    /** Puts [parking] at [place]; false if it isn't stored any more. */
    suspend fun move(parking: Parking, place: Place): Boolean = edit(parking.source) {
        when (val source = parking.source) {
            is ParkingSource.Pin -> parkPins.move(source.id, place.toLatLon())
            is ParkingSource.Mark -> parkingMarks.move(source.id, parking.timeMillis, place.toLatLon())
            is ParkingSource.RideEnd -> false
        }
    }

    suspend fun setNote(source: ParkingSource, note: String): Boolean = edit(source) {
        when (source) {
            is ParkingSource.Pin -> parkPins.setNote(source.id, note)
            is ParkingSource.Mark -> parkingMarks.setNote(source.id, note)
            is ParkingSource.RideEnd -> false
        }
    }

    /** Null takes the photo away. */
    suspend fun setPhoto(source: ParkingSource, photo: Picture?): Boolean = edit(source) {
        photographed(source)?.let { photos.set(it, photo) } != null
    }

    /** One doesn't do this for a bus, so the vehicle at a pin is tracked from then on. */
    private suspend fun edit(source: ParkingSource, change: suspend () -> Boolean): Boolean = editing.withLock {
        val isChanged = change()
        if (isChanged && source is ParkingSource.Pin) parkPins.claim(source.id)
        if (isChanged) afterEdit()
        isChanged
    }
}

/** What a photo of the parking is stored with; null for one that isn't stored itself. */
internal fun photographed(source: ParkingSource): Photographed? = when (source) {
    is ParkingSource.Pin -> Photographed.Pin(source.id)
    is ParkingSource.Mark -> Photographed.Mark(source.id)
    is ParkingSource.RideEnd -> null
}
