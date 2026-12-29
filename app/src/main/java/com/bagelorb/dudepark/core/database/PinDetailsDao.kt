package com.bagelorb.dudepark.core.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction

/** What the user adds to a park pin; the rest of the table is the [ParkPinDao]'s. */
@Dao
interface PinDetailsDao {
    @Query("SELECT * FROM park_pins WHERE id = :id")
    suspend fun get(id: Long): ParkPinEntity?

    /**
     * Moves the pin on the map, with how accurate that is; null for all is where it was found. The user said at [saidMillis] that it
     * stands there, unless it is gone. How many there were with that id.
     */
    @Query(
        "UPDATE park_pins SET moved_lat = :lat, moved_lon = :lon, moved_accuracy_meters = :accuracy, " +
            "said_millis = CASE WHEN removed_millis IS NULL THEN :saidMillis ELSE said_millis END WHERE id = :id",
    )
    suspend fun move(id: Long, lat: Double?, lon: Double?, accuracy: Float?, saidMillis: Long?): Int

    @Query("UPDATE park_pins SET note = :note WHERE id = :id")
    suspend fun setNote(id: Long, note: String?): Int

    /**
     * Tracks the vehicle at the pin, unless it is already, and stores that the user saw it there at [nowMillis], if it still is.
     * Returns whether it wasn't yet.
     */
    @Transaction
    suspend fun claim(pinId: Long, nowMillis: Long): Boolean {
        val isClaimed = setTrackedAt(pinId) > 0
        if (isClaimed) setSaid(pinId, nowMillis)
        return isClaimed
    }

    @Query("UPDATE park_pins SET said_millis = :nowMillis WHERE id = :pinId AND removed_millis IS NULL")
    suspend fun setSaid(pinId: Long, nowMillis: Long)

    @Query("UPDATE vehicles SET is_known = 1 WHERE $IS_OTHER AND id = (SELECT vehicle_id FROM park_pins WHERE id = :pinId)")
    suspend fun setTrackedAt(pinId: Long): Int
}
