package com.bagelorb.dudepark.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Row of the `labels` table. The app no longer shows labels; the table stays so that an update and a restore lose nothing.
 * The class is stored by name; only a restore reads it, to compare rows.
 */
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
