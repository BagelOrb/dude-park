package com.bagelorb.dudepark.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ClassCorrection

/** Row of the `class_corrections` table; the class is stored by name. */
@Entity(tableName = "class_corrections")
data class ClassCorrectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "start_millis") val startMillis: Long,
    @ColumnInfo(name = "end_millis") val endMillis: Long,
    @ColumnInfo(name = "activity_class") val activityClass: String,
    @ColumnInfo(name = "created_millis") val createdMillis: Long,
)

internal fun ClassCorrection.toEntity() = ClassCorrectionEntity(id, startMillis, endMillis, activityClass.name, createdMillis)

/** Null for a class this version doesn't know. */
internal fun ClassCorrectionEntity.toModel(): ClassCorrection? = ActivityClass.entries.firstOrNull { it.name == activityClass }
    ?.let { ClassCorrection(id, startMillis, endMillis, it, createdMillis) }
