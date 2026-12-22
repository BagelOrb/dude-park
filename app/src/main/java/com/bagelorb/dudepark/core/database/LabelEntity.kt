package com.bagelorb.dudepark.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.ParkingMark

/** Row of the `labels` table: ground truth, apart from the recorded log. The class is stored by its name. */
@Entity(tableName = "labels", indices = [Index("start_millis")])
data class LabelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "start_millis") val startMillis: Long,
    @ColumnInfo(name = "end_millis") val endMillis: Long,
    @ColumnInfo(name = "label_class") val labelClass: String,
    val note: String?,
    @ColumnInfo(name = "created_millis") val createdMillis: Long,
    @ColumnInfo(name = "updated_millis") val updatedMillis: Long,
)

/** Row of the `parking_marks` table. */
@Entity(tableName = "parking_marks", indices = [Index("time_millis")])
data class ParkingMarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "time_millis") val timeMillis: Long,
    val lat: Double,
    val lon: Double,
    val note: String?,
    @ColumnInfo(name = "created_millis") val createdMillis: Long,
)

internal fun Label.toEntity() = LabelEntity(id, startMillis, endMillis, labelClass.name, note, createdMillis, updatedMillis)

internal fun LabelEntity.toModel() = Label(id, startMillis, endMillis, LabelClass.valueOf(labelClass), note, createdMillis, updatedMillis)

internal fun ParkingMark.toEntity() = ParkingMarkEntity(id, timeMillis, latitude, longitude, note, createdMillis)

internal fun ParkingMarkEntity.toModel() = ParkingMark(id, timeMillis, lat, lon, note, createdMillis)
