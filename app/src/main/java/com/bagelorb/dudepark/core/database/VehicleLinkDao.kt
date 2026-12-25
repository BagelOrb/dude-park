package com.bagelorb.dudepark.core.database

import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction

private const val OF_UNKNOWN_VEHICLE = "vehicle_id IN (SELECT id FROM vehicles WHERE is_known = 0)"

/** Also one of a vehicle that was forgotten. */
private const val WITHOUT_VEHICLE = "(vehicle_id IS NULL OR vehicle_id NOT IN (SELECT id FROM vehicles))"

/**
 * Which vehicle each park pin is of: the part of [ParkPinDao] that links them. An unknown vehicle is one that the user has said nothing
 * about; what is of it is only what the app thinks, so it can be worked out anew.
 */
interface VehicleLinkDao {
    @Query("SELECT * FROM park_pins ORDER BY time_millis ASC, id ASC")
    suspend fun getAll(): List<ParkPinEntity>

    @Insert
    suspend fun insertVehicle(entity: VehicleEntity): Long

    /** Does nothing for a pin of a known vehicle. */
    @Query("UPDATE park_pins SET vehicle_id = :vehicleId WHERE id = :id AND ($WITHOUT_VEHICLE OR $OF_UNKNOWN_VEHICLE)")
    suspend fun link(id: Long, vehicleId: Long)

    @Query("SELECT COUNT(*) FROM park_pins WHERE $WITHOUT_VEHICLE")
    suspend fun countWithoutVehicle(): Int

    @Query("SELECT * FROM vehicles ORDER BY id ASC")
    suspend fun getVehicles(): List<VehicleEntity>

    /**
     * Gives the pins that are of no vehicle one, by what [linksOf] says of all pins and vehicles: the ids of the pins
     * per vehicle. With them can be all pins of an unknown one, which goes then.
     */
    @Transaction
    suspend fun linkVehicles(linksOf: (List<ParkPinEntity>, List<VehicleEntity>) -> Map<VehicleEntity, Set<Long>>) {
        if (countWithoutVehicle() == 0) return
        linksOf(getAll(), getVehicles()).forEach { (vehicle, pinIds) ->
            val vehicleId = if (vehicle.id == 0L) insertVehicle(vehicle) else vehicle.id
            val merged = pinIds.mapNotNull { unknownVehicleOf(it) }.distinct()
            pinIds.forEach { link(it, vehicleId) }
            merged.forEach { forgetUnknown(it) }
        }
    }

    @Query("SELECT id FROM vehicles WHERE is_known = 0 AND id = (SELECT vehicle_id FROM park_pins WHERE id = :pinId)")
    suspend fun unknownVehicleOf(pinId: Long): Long?

    @Query("DELETE FROM vehicles WHERE id = :id AND is_known = 0")
    suspend fun forgetUnknown(id: Long)

    /** Leaves the pins of them without a vehicle, until they are linked anew. */
    @Query("DELETE FROM vehicles WHERE is_known = 0")
    suspend fun forgetAllUnknown()

    /**
     * Says which known vehicle the pin is of, unless it is of one already. The other pins of the unknown one it was of are to be linked
     * anew, as that may be this one too.
     */
    @Transaction
    suspend fun setVehicle(id: Long, vehicleId: Long) {
        unknownVehicleOf(id)?.let { forgetUnknown(it) }
        link(id, vehicleId)
    }

    @Query("UPDATE vehicles SET is_known = 1 WHERE id = :id")
    suspend fun setKnown(id: Long)

    /** Not for one that has got a name or a look. */
    @Query("UPDATE vehicles SET is_known = 0 WHERE id = :id AND COALESCE(name, icon, color, picture) IS NULL")
    suspend fun setUnknown(id: Long)
}
