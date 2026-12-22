package com.bagelorb.dudepark.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Transport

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
)

internal fun ParkPin.toEntity() = ParkPinEntity(id, timeMillis, latitude, longitude, transport.name, createdMillis, removedMillis)

internal fun ParkPinEntity.toModel() = ParkPin(id, timeMillis, lat, lon, Transport.valueOf(transport), createdMillis, removedMillis)
