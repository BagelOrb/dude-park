package com.bagelorb.dudepark.core.database

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.AutoMigrationSpec
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        LocEntity::class,
        ActivityEstimateEntity::class,
        SettingsSnapshotEntity::class,
        LabelEntity::class,
        ParkingMarkEntity::class,
        ParkPinEntity::class,
        VehicleEntity::class,
        SpotPhotoEntity::class,
        ClassCorrectionEntity::class,
    ],
    version = DudeParkDatabase.VERSION,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8),
        AutoMigration(from = 8, to = 9),
        AutoMigration(from = 9, to = 10),
        AutoMigration(from = 10, to = 11),
        AutoMigration(from = 11, to = 12),
        AutoMigration(from = 12, to = 13),
        AutoMigration(from = 13, to = 14, spec = AccuracyFromLog::class),
        AutoMigration(from = 14, to = 15),
    ],
)
abstract class DudeParkDatabase : RoomDatabase() {
    abstract fun locDao(): LocDao

    abstract fun activityEstimateDao(): ActivityEstimateDao

    abstract fun settingsSnapshotDao(): SettingsSnapshotDao

    abstract fun labelDao(): LabelDao

    abstract fun parkingMarkDao(): ParkingMarkDao

    abstract fun parkPinDao(): ParkPinDao

    abstract fun vehicleDao(): VehicleDao

    abstract fun pinDetailsDao(): PinDetailsDao

    abstract fun spotPhotoDao(): SpotPhotoDao

    abstract fun classCorrectionDao(): ClassCorrectionDao

    companion object {
        /** Keep in step with the exported schema; `scripts/version-table.py` reads it from here. */
        const val VERSION = 15

        const val FILE_NAME = "dudepark.db"
    }
}

/**
 * What was parked before accuracies were stored gets that of the loc it was made from: a trip ends at the time of a loc, and a parking
 * mark is set at one. A mark can have been moved since, so it must still be exactly there. The accuracy of the rest stays unknown.
 */
internal class AccuracyFromLog : AutoMigrationSpec {
    override fun onPostMigrate(db: SupportSQLiteDatabase) {
        val isThere = "l.latitude = parking_marks.lat AND l.longitude = parking_marks.lon"
        listOf("park_pins" to "1", "parking_marks" to isThere).forEach { (table, condition) ->
            db.execSQL(
                "UPDATE $table SET accuracy_meters = (SELECT l.accuracy_meters FROM location_fix l " +
                    "WHERE l.time_millis = $table.time_millis AND l.accuracy_meters > 0 AND $condition)",
            )
        }
    }
}
