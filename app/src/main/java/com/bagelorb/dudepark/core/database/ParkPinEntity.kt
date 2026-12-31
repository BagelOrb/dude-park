package com.bagelorb.dudepark.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.bagelorb.dudepark.core.model.LatLon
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
    /** Where the user put it; null together with [movedLon]. */
    @ColumnInfo(name = "moved_lat") val movedLat: Double? = null,
    @ColumnInfo(name = "moved_lon") val movedLon: Double? = null,
    val note: String? = null,
    /** Whether the user set it, and not the end of a trip. */
    @ColumnInfo(name = "set_by_hand", defaultValue = "0") val setByHand: Boolean = false,
    /** Of [lat] and [lon], in metres; null when unknown. */
    @ColumnInfo(name = "accuracy_meters") val accuracyMeters: Float? = null,
    /** Of [movedLat] and [movedLon], in metres; null when unknown. */
    @ColumnInfo(name = "moved_accuracy_meters") val movedAccuracyMeters: Float? = null,
    @ColumnInfo(name = "trip_said_millis") val tripSaidMillis: Long? = null,
)

internal fun ParkPin.toEntity() = ParkPinEntity(
    id, timeMillis, latitude, longitude, transport.name, createdMillis, removal?.atMillis, removal?.by?.name, vehicle?.id,
    keptMillis, saidMillis, movedTo?.latitude, movedTo?.longitude, note, isSet,
    accuracyMeters, movedTo?.accuracyMeters, tripSaidMillis,
)

/** To tell whether a trip or a swap changed the row: without what the user can add to the pin at any time. */
internal fun ParkPinEntity.withoutDetails() =
    copy(movedLat = null, movedLon = null, movedAccuracyMeters = null, note = null, saidMillis = null)

/** This row, but with what the user changed of the [stored] one since it was as [expected]. */
internal fun ParkPinEntity.withDetailsOf(stored: ParkPinEntity, expected: ParkPinEntity): ParkPinEntity {
    val isMoved = stored.movedLat != expected.movedLat || stored.movedLon != expected.movedLon ||
        stored.movedAccuracyMeters != expected.movedAccuracyMeters
    return copy(
        movedLat = if (isMoved) stored.movedLat else movedLat,
        movedLon = if (isMoved) stored.movedLon else movedLon,
        movedAccuracyMeters = if (isMoved) stored.movedAccuracyMeters else movedAccuracyMeters,
        note = if (stored.note == expected.note) note else stored.note,
        saidMillis = if (stored.saidMillis == expected.saidMillis) saidMillis else stored.saidMillis,
    )
}

/** With its vehicle out of [vehicles], which are by their id; [photographed] are the ids of the pins with a photo. */
internal fun ParkPinEntity.toModel(vehicles: Map<Long, Vehicle>, photographed: Set<Long> = emptySet()): ParkPin {
    val removal = removedMillis?.let { PinRemoval(it, removedBy?.let(PinRemoval.By::valueOf) ?: PinRemoval.By.USER) }
    val vehicle = vehicleId?.let(vehicles::get)
    val movedTo = if (movedLat != null && movedLon != null) LatLon(movedLat, movedLon, movedAccuracyMeters) else null
    return ParkPin(
        id, timeMillis, lat, lon, Transport.valueOf(transport), createdMillis, removal, vehicle, keptMillis, saidMillis, movedTo, note,
        hasPhoto = id in photographed, isSet = setByHand, accuracyMeters = accuracyMeters, tripSaidMillis = tripSaidMillis,
    )
}
