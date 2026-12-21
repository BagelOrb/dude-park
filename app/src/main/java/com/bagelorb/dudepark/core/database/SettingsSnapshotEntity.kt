package com.bagelorb.dudepark.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.bagelorb.dudepark.core.settings.SettingsSnapshot
import java.time.Instant

/** The one row (`id` = 1) that mirrors `settings.json` so a backup of the database carries the settings. */
@Entity(tableName = "settings_snapshot")
data class SettingsSnapshotEntity(
    @PrimaryKey val id: Int = ROW_ID,
    val json: String,
    @ColumnInfo(name = "savedAt") val savedAt: Long,
) {
    companion object {
        const val ROW_ID = 1
    }
}

internal fun SettingsSnapshotEntity.toModel() = SettingsSnapshot(json, Instant.ofEpochMilli(savedAt))
