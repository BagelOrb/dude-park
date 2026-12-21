package com.bagelorb.dudepark.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import java.time.Instant

/** Row of the activity estimate log: one nullable confidence column per activity type (null = not reported). */
@Entity(tableName = "activity_estimate", indices = [Index("time_millis")])
data class ActivityEstimateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "time_millis") val timeMillis: Long,
    @ColumnInfo(name = "in_vehicle") val inVehicle: Int?,
    @ColumnInfo(name = "on_bicycle") val onBicycle: Int?,
    @ColumnInfo(name = "on_foot") val onFoot: Int?,
    val walking: Int?,
    val running: Int?,
    val still: Int?,
    val tilting: Int?,
    val unknown: Int?,
)

internal fun ActivityEstimate.toEntity() = ActivityEstimateEntity(
    timeMillis = time.toEpochMilli(),
    inVehicle = confidences[ActivityType.IN_VEHICLE],
    onBicycle = confidences[ActivityType.ON_BICYCLE],
    onFoot = confidences[ActivityType.ON_FOOT],
    walking = confidences[ActivityType.WALKING],
    running = confidences[ActivityType.RUNNING],
    still = confidences[ActivityType.STILL],
    tilting = confidences[ActivityType.TILTING],
    unknown = confidences[ActivityType.UNKNOWN],
)

internal fun ActivityEstimateEntity.toModel() = ActivityEstimate(
    time = Instant.ofEpochMilli(timeMillis),
    confidences = listOf(
        ActivityType.IN_VEHICLE to inVehicle,
        ActivityType.ON_BICYCLE to onBicycle,
        ActivityType.ON_FOOT to onFoot,
        ActivityType.WALKING to walking,
        ActivityType.RUNNING to running,
        ActivityType.STILL to still,
        ActivityType.TILTING to tilting,
        ActivityType.UNKNOWN to unknown,
    ).mapNotNull { (type, confidence) -> confidence?.let { type to it } }.toMap(),
)
