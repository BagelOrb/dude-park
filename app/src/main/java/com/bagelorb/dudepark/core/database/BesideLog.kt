package com.bagelorb.dudepark.core.database

import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/** The tables that grow with every minute of tracking: the location log and the activity estimates. */
val LOG_TABLES = setOf("location_fix", "activity_estimate")

/** The table with the copy of the settings file. */
const val SETTINGS_TABLE = "settings_snapshot"

/**
 * Emits at once, and then whenever something was written to another table than the [LOG_TABLES], whoever wrote it: the user, the
 * [parkings][com.bagelorb.dudepark.core.pins.ParkPinKeeper] or a restore. A table that is added later is among them.
 */
@Suppress("SpreadOperator") // once, and of a few names
fun RoomDatabase.changesBesideLog(): Flow<Unit> = flow {
    val tables = openHelper.readableDatabase.query(
        "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT GLOB 'sqlite_*' " +
            "AND name NOT IN ('android_metadata', 'room_master_table')",
    ).use { row -> List(row.count) { row.moveToPosition(it).let { row.getString(0) } } } - LOG_TABLES
    emitAll(invalidationTracker.createFlow(*tables.toTypedArray()).map { })
}
