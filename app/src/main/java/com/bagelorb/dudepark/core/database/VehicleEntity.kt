package com.bagelorb.dudepark.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.bagelorb.dudepark.core.model.Picture
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle

/** Row of the `vehicles` table: a [Vehicle]. The transport is stored by its name, the picture as the bytes of a JPEG file. */
@Entity(tableName = "vehicles")
class VehicleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transport: String,
    @ColumnInfo(name = "created_millis") val createdMillis: Long,
    val name: String?,
    val icon: String?,
    val color: String?,
    val picture: ByteArray?,
    /** Whether the user has said something about it; so it was for all from before this column. */
    @ColumnInfo(name = "is_known", defaultValue = "1") val isKnown: Boolean,
)

internal fun Vehicle.toEntity() = VehicleEntity(id, transport.name, createdMillis, name, icon, color, picture?.jpeg, isKnown)

internal fun VehicleEntity.toModel() =
    Vehicle(id, Transport.valueOf(transport), createdMillis, name, icon, color, picture?.let(::Picture), isKnown)
