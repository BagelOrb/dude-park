package com.bagelorb.dudepark.core.spots

import com.bagelorb.dudepark.core.data.ParkedPins
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.data.Photographed
import com.bagelorb.dudepark.core.data.SpotPhotoRepository
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
import kotlinx.coroutines.flow.first

/** What a correction changed, enough to take it back: the mark it [added], the pin it removed and the mark it deleted. */
data class SpotUndo(val added: Long? = null, val removedPin: Long? = null, val deletedMark: ParkingMark? = null)

/** What the user says about where it is parked. Each returns how to take it back, or null when nothing could be changed. */
interface SpotActions {
    /** It is parked at [place] since [timeMillis], and not at [instead]. */
    suspend fun parkedAt(place: Place, timeMillis: Long, instead: ParkingSpot?): SpotUndo?

    /** It is parked at [spot], one known already, and not at [instead]. */
    suspend fun confirm(spot: ParkingSpot, instead: ParkingSpot?): SpotUndo?

    /** Nothing is parked at [spot]. */
    suspend fun remove(spot: ParkingSpot): SpotUndo?

    suspend fun undo(undo: SpotUndo)
}

/**
 * [SpotActions] on my own parking marks and park pins. The user's word is stored as a parking mark, never as a pin: pins belong to the
 * trips, which would take away one that no trip left. The mark made last is the one that counts, so an earlier one that turns out wrong
 * stays, as history, until the user removes it. [afterEdit] is told about every change, so it can back the database up.
 */
class StoredSpotActions(
    private val parkingMarks: ParkingMarkRepository,
    private val parkPins: ParkedPins,
    private val photos: SpotPhotoRepository,
    private val afterEdit: () -> Unit,
) : SpotActions {
    override suspend fun parkedAt(place: Place, timeMillis: Long, instead: ParkingSpot?): SpotUndo? =
        mark(place, timeMillis, instead, known = null)

    override suspend fun confirm(spot: ParkingSpot, instead: ParkingSpot?): SpotUndo? =
        mark(spot.place, spot.timeMillis, instead, known = spot)

    /** Makes a mark, which gets the note and the photo of the spot that was [known] there and goes in place of it if that is a mark. */
    private suspend fun mark(place: Place, timeMillis: Long, instead: ParkingSpot?, known: ParkingSpot?): SpotUndo? {
        val again = (known?.source as? SpotSource.Mark)?.let { stored(it) }
        // First the new one: when that fails, the old ones are still there.
        val added = parkingMarks.add(timeMillis, place.latitude, place.longitude, again?.note ?: known?.note) ?: return null
        known?.let { photographed(it.source) }?.let { photos.copy(it, Photographed.Mark(added.id)) }
        val wrongPin = (instead?.source as? SpotSource.Pin)?.id
        val undo = SpotUndo(
            added = added.id,
            removedPin = wrongPin?.takeIf { parkPins.remove(it) },
            deletedMark = again?.takeIf { parkingMarks.delete(it.id) },
        )
        afterEdit()
        return undo
    }

    override suspend fun remove(spot: ParkingSpot): SpotUndo? {
        val undo = when (val source = spot.source) {
            is SpotSource.Pin -> SpotUndo(removedPin = source.id).takeIf { parkPins.remove(source.id) }
            is SpotSource.Mark -> stored(source)?.takeIf { parkingMarks.delete(it.id) }?.let { SpotUndo(deletedMark = it) }
            is SpotSource.RideEnd -> null
        }
        if (undo != null) afterEdit()
        return undo
    }

    private suspend fun stored(source: SpotSource.Mark): ParkingMark? =
        parkingMarks.observeBetween(TimeWindow(null, null)).first().firstOrNull { it.id == source.id }

    override suspend fun undo(undo: SpotUndo) {
        undo.removedPin?.let { parkPins.putBack(it) }
        undo.deletedMark?.let { parkingMarks.restore(it) }
        undo.added?.let { parkingMarks.delete(it) }
        afterEdit()
    }
}
