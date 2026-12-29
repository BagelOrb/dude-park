package com.bagelorb.dudepark.core.spots

import com.bagelorb.dudepark.core.data.ParkPinRepository
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.data.Photographed
import com.bagelorb.dudepark.core.data.SpotPhotoRepository
import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.Picture
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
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
    private val photos: SpotPhotoRepository,
    private val afterEdit: () -> Unit,
) {
    /** One at a time and in order, or a note could end up as it was a letter ago. */
    private val editing = Mutex()

    fun photo(source: SpotSource): Flow<Picture?> = photographed(source)?.let { photos.observe(it) } ?: flowOf(null)

    /** Puts [spot] at [place]; false if it isn't stored any more. */
    suspend fun move(spot: ParkingSpot, place: Place): Boolean = edit(spot.source) {
        when (val source = spot.source) {
            is SpotSource.Pin -> parkPins.move(source.id, LatLon(place.latitude, place.longitude))
            is SpotSource.Mark -> parkingMarks.move(source.id, spot.timeMillis, place.latitude, place.longitude)
            is SpotSource.RideEnd -> false
        }
    }

    suspend fun setNote(source: SpotSource, note: String): Boolean = edit(source) {
        when (source) {
            is SpotSource.Pin -> parkPins.setNote(source.id, note)
            is SpotSource.Mark -> parkingMarks.setNote(source.id, note)
            is SpotSource.RideEnd -> false
        }
    }

    /** Null takes the photo away. */
    suspend fun setPhoto(source: SpotSource, photo: Picture?): Boolean = edit(source) {
        photographed(source)?.let { photos.set(it, photo) } != null
    }

    /** One doesn't do this for a bus, so the vehicle at a pin becomes the user's own with it. */
    private suspend fun edit(source: SpotSource, change: suspend () -> Boolean): Boolean = editing.withLock {
        val isChanged = change()
        if (isChanged && source is SpotSource.Pin) parkPins.claim(source.id)
        if (isChanged) afterEdit()
        isChanged
    }
}

/** What a photo of the spot is stored with; null for one that isn't stored itself. */
internal fun photographed(source: SpotSource): Photographed? = when (source) {
    is SpotSource.Pin -> Photographed.Pin(source.id)
    is SpotSource.Mark -> Photographed.Mark(source.id)
    is SpotSource.RideEnd -> null
}
