package com.bagelorb.dudepark.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.bagelorb.dudepark.core.model.LocationFix
import java.time.Instant

/** Row of the location log. Mirrors [LocationFix]; the time is stored as epoch milliseconds (UTC). */
@Entity(tableName = "location_fix", indices = [Index("time_millis")])
data class LocationFixEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val latitude: Double,
    val longitude: Double,
    @ColumnInfo(name = "accuracy_meters") val accuracyMeters: Float?,
    @ColumnInfo(name = "altitude_meters") val altitudeMeters: Double?,
    @ColumnInfo(name = "speed_mps") val speedMetersPerSecond: Float?,
    @ColumnInfo(name = "bearing_degrees") val bearingDegrees: Float?,
    @ColumnInfo(name = "time_millis") val timeMillis: Long,
    val provider: String,
)

internal fun LocationFix.toEntity() = LocationFixEntity(
    latitude = latitude,
    longitude = longitude,
    accuracyMeters = accuracyMeters,
    altitudeMeters = altitudeMeters,
    speedMetersPerSecond = speedMetersPerSecond,
    bearingDegrees = bearingDegrees,
    timeMillis = time.toEpochMilli(),
    provider = provider,
)

internal fun LocationFixEntity.toModel() = LocationFix(
    latitude = latitude,
    longitude = longitude,
    accuracyMeters = accuracyMeters,
    altitudeMeters = altitudeMeters,
    speedMetersPerSecond = speedMetersPerSecond,
    bearingDegrees = bearingDegrees,
    time = Instant.ofEpochMilli(timeMillis),
    provider = provider,
)
