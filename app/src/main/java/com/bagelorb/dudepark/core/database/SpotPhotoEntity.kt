package com.bagelorb.dudepark.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity

/** Row of the `spot_photos` table: the photo of one parking, as the bytes of a JPEG file. */
@Entity(tableName = "spot_photos", primaryKeys = ["kind", "spot_id"])
class SpotPhotoEntity(
    /** What [spotId] is the id of: a [PIN] or a [MARK]. */
    val kind: String,
    @ColumnInfo(name = "spot_id") val spotId: Long,
    val photo: ByteArray,
) {
    companion object {
        const val PIN = "PIN"
        const val MARK = "MARK"
    }
}
