package com.bagelorb.dudepark.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle

/** Row of the `park_pins` table: a [ParkPin], kept after its removal. The transport is stored by its name. */
@Entity(tableName = "park_pins", indices = [Index("time_millis")])
data class ParkPinEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "time_millis") val timeMillis: Long,
    val lat: Double,
    val lon: Double,
    val transport: String,
    @ColumnInfo(name = "created_millis") val createdMillis: Long,
    @ColumnInfo(name = "removed_millis") val removedMillis: Long?,
    /** Who removed it, by its name; null together with [removedMillis]. */
    @ColumnInfo(name = "removed_by") val removedBy: String?,
    /** The row in `vehicles`, or null. */
    @ColumnInfo(name = "vehicle_id") val vehicleId: Long? = null,
    @ColumnInfo(name = "kept_millis") val keptMillis: Long? = null,
    @ColumnInfo(name = "said_millis") val saidMillis: Long? = null,
)

internal fun ParkPin.toEntity() = ParkPinEntity(
    id, timeMillis, latitude, longitude, transport.name, createdMillis, removal?.atMillis, removal?.by?.name, vehicle?.id,
    keptMillis, saidMillis,
)

/** With its vehicle out of [vehicles], which are by their id. */
internal fun ParkPinEntity.toModel(vehicles: Map<Long, Vehicle>): ParkPin {
    val removal = removedMillis?.let { PinRemoval(it, removedBy?.let(PinRemoval.By::valueOf) ?: PinRemoval.By.USER) }
    val vehicle = vehicleId?.let(vehicles::get)
    return ParkPin(id, timeMillis, lat, lon, Transport.valueOf(transport), createdMillis, removal, vehicle, keptMillis, saidMillis)
}
