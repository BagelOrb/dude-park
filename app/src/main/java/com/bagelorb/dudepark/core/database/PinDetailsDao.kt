package com.bagelorb.dudepark.core.database

import androidx.room.Dao
import androidx.room.Query

/** What the user adds to a park pin; the rest of the table is the [ParkPinDao]'s. */
@Dao
interface PinDetailsDao {
    @Query("SELECT * FROM park_pins WHERE id = :id")
    suspend fun get(id: Long): ParkPinEntity?

    /**
     * Moves the pin on the map; null for both is where it was found. The user said at [saidMillis] that it stands there, unless it is
     * gone. How many there were with that id.
     */
    @Query(
        "UPDATE park_pins SET moved_lat = :lat, moved_lon = :lon, " +
            "said_millis = CASE WHEN removed_millis IS NULL THEN :saidMillis ELSE said_millis END WHERE id = :id",
    )
    suspend fun move(id: Long, lat: Double?, lon: Double?, saidMillis: Long?): Int

    @Query("UPDATE park_pins SET note = :note WHERE id = :id")
    suspend fun setNote(id: Long, note: String?): Int
}
