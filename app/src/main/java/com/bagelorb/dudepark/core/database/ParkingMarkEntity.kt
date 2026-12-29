package com.bagelorb.dudepark.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.bagelorb.dudepark.core.model.ParkingMark

/** Row of the `parking_marks` table. */
@Entity(tableName = "parking_marks", indices = [Index("time_millis")])
data class ParkingMarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "time_millis") val timeMillis: Long,
    val lat: Double,
    val lon: Double,
    val note: String?,
    @ColumnInfo(name = "created_millis") val createdMillis: Long,
    /** In metres; null when unknown. */
    @ColumnInfo(name = "accuracy_meters") val accuracyMeters: Float? = null,
)

internal fun ParkingMark.toEntity() = ParkingMarkEntity(id, timeMillis, latitude, longitude, note, createdMillis, accuracyMeters)

internal fun ParkingMarkEntity.toModel() = ParkingMark(id, timeMillis, lat, lon, note, createdMillis, accuracyMeters)
