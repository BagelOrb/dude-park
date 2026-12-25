package com.bagelorb.dudepark.core.export

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.ClassCorrection
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.settings.Settings
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** The name and version of the export file format ([docs/design/export-format.md](docs/design/export-format.md)). */
object ExportFormat {
    const val NAME = "dudepark-export"

    /** Bumped when a field changes meaning; the reader accepts this and every older version. */
    const val VERSION = 2
}

/** The build that wrote the file. */
data class ExportApp(val versionName: String, val versionCode: Int, val commit: String, val databaseVersion: Int)

data class ExportDevice(val model: String, val androidApi: Int)

/**
 * The part of the log the file holds, `[from, to)`; a null bound is open. [choice] names the time filter that was chosen (`last24h`,
 * `custom`, …).
 */
data class ExportRange(val from: Instant?, val to: Instant?, val choice: String) {
    fun window() = TimeWindow(from?.toEpochMilli(), to?.toEpochMilli())
}

/**
 * Everything in the file but the settings and the rows. [zone] is the zone of the exporting phone at export time: it only
 * decides the offsets written next to the instants.
 */
data class ExportHeader(
    val exportedAt: Instant,
    val app: ExportApp,
    val device: ExportDevice,
    val zone: ZoneId,
    val range: ExportRange,
)

/** A file that was read: the [header], the sender's [settings] (null if they can't be read by this app) and the rows. */
class ExportFile(
    val header: ExportHeader,
    val settings: Settings?,
    val locs: List<Loc>,
    val estimates: List<ActivityEstimate>,
    /** Version 2 and later; empty for a version 1 file. The ids are not in the file: they are 0. */
    val parkingMarks: List<ParkingMark> = emptyList(),
    /** Optional; the ids are 0, as those of the marks. */
    val classCorrections: List<ClassCorrection> = emptyList(),
)

/** The key of an activity type in the file: the name of its database column (`in_vehicle`, `on_foot`, …). */
internal val ActivityType.exportKey: String get() = name.lowercase(Locale.ROOT)

/** An activity class in the file (`vehicle`, `on_foot`, …). */
internal val ActivityClass.exportKey: String get() = name.lowercase(Locale.ROOT)
