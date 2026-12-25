package com.bagelorb.dudepark.core.spots

import com.bagelorb.dudepark.core.data.ParkedPins
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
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

    /** Nothing is parked at [spot]. */
    suspend fun remove(spot: ParkingSpot): SpotUndo?

    suspend fun undo(undo: SpotUndo)
}

/**
 * [SpotActions] on my own parking marks and park pins. The user's word is stored as a parking mark, never as a pin: pins belong to the
 * trips, which would take away one that no trip left. [afterEdit] is told about every change, so it can back the database up.
 */
class StoredSpotActions(
    private val parkingMarks: ParkingMarkRepository,
    private val parkPins: ParkedPins,
    private val afterEdit: () -> Unit,
) : SpotActions {
    override suspend fun parkedAt(place: Place, timeMillis: Long, instead: ParkingSpot?): SpotUndo? {
        // First the new one: when that fails, the old one is still there.
        val added = parkingMarks.add(timeMillis, place.latitude, place.longitude, note = null) ?: return null
        val removed = instead?.let { takeAway(it) } ?: SpotUndo()
        afterEdit()
        return removed.copy(added = added.id)
    }

    override suspend fun remove(spot: ParkingSpot): SpotUndo? = takeAway(spot)?.also { afterEdit() }

    private suspend fun takeAway(spot: ParkingSpot): SpotUndo? = when (val source = spot.source) {
        is SpotSource.Pin -> if (parkPins.remove(source.id)) SpotUndo(removedPin = source.id) else null
        is SpotSource.Mark -> {
            val mark = parkingMarks.observeBetween(TimeWindow(null, null)).first().firstOrNull { it.id == source.id }
            if (mark != null && parkingMarks.delete(mark.id)) SpotUndo(deletedMark = mark) else null
        }
        is SpotSource.RideEnd -> null
    }

    override suspend fun undo(undo: SpotUndo) {
        undo.removedPin?.let { parkPins.putBack(it) }
        undo.deletedMark?.let { parkingMarks.add(it.timeMillis, it.latitude, it.longitude, it.note) }
        undo.added?.let { parkingMarks.delete(it) }
        afterEdit()
    }
}
