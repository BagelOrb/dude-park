package com.bagelorb.dudepark.core.export

import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LabelRepository
import com.bagelorb.dudepark.core.data.LocationFixRepository
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsRepository
import com.bagelorb.dudepark.core.settings.TimeFilter
import com.bagelorb.dudepark.core.settings.toSettingValues
import java.io.File
import java.io.OutputStream
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** How many rows an export of a range holds, for the dialog. */
data class ExportCounts(val fixes: Int, val estimates: Int)

/**
 * Exports my own log (with my settings) for a [TimeFilter]: to a file in the cache for the share sheet, or to a document the user
 * picked. The work runs off the main thread and streams ([ExportWriter]). [clock] decides "now" and the zone of the offsets.
 */
class DataExporter(
    private val fixes: LocationFixRepository,
    private val estimates: ActivityEstimateRepository,
    labels: LabelRepository,
    parkingMarks: ParkingMarkRepository,
    private val settings: SettingsRepository,
    private val app: ExportApp,
    private val device: ExportDevice,
    private val clock: Clock,
    private val cacheDir: File,
    /** How far before a range its estimates reach (the detection's `estimateMaxAge`, which the settings can change). */
    private val estimateLookback: () -> Duration,
    private val openOutput: (uri: String) -> OutputStream,
    private val log: (String) -> Unit,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val writer = ExportWriter(fixes, estimates, labels, parkingMarks)

    /**
     * The name to offer for an export of [filter] made now: `dudepark-export-<first day>_<last day>.json` (local days, both included).
     * A range without a start begins at my oldest fix, one without an end ends today.
     */
    suspend fun fileName(filter: TimeFilter): String {
        val window = filter.window(clock)
        val today = clock.instant().atZone(clock.zone).toLocalDate()
        val first = (window.fromMillis ?: fixes.observeOldest().first()?.time?.toEpochMilli())
            ?.let { Instant.ofEpochMilli(it).atZone(clock.zone).toLocalDate() } ?: today
        // The window's end is exclusive: the last included day is the one just before it.
        val last = window.toMillis?.let { Instant.ofEpochMilli(it - 1).atZone(clock.zone).toLocalDate() } ?: today
        return "dudepark-export-${first}_$last.json"
    }

    suspend fun counts(filter: TimeFilter): ExportCounts = withContext(dispatcher) {
        val range = rangeOf(filter)
        ExportCounts(fixes.count(range.window()), estimates.count(ExportWriter.estimateWindow(range, estimateLookback())))
    }

    /**
     * Writes the export to `exports/` in the cache and returns the file (for a share sheet). Earlier exports are removed first, so
     * the location history doesn't pile up there. Throws [java.io.IOException] if writing fails; no partial file is left.
     */
    suspend fun writeToCache(filter: TimeFilter): File = withContext(dispatcher) {
        val directory = File(cacheDir, EXPORT_DIR)
        directory.mkdirs()
        directory.listFiles()?.forEach { it.delete() }
        val file = File(directory, fileName(filter))
        try {
            write(file.outputStream(), filter)
        } catch (e: Throwable) {
            file.delete()
            throw e
        }
        file
    }

    /** Writes the export to the document [uri] the user picked; false (logged) if that fails. */
    suspend fun writeToDocument(filter: TimeFilter, uri: String): Boolean = withContext(dispatcher) {
        try {
            write(openOutput(uri), filter)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Saving the export to $uri failed: $e")
            false
        }
    }

    private suspend fun write(stream: OutputStream, filter: TimeFilter) {
        val header = ExportHeader(clock.instant(), app, device, clock.zone, rangeOf(filter))
        stream.bufferedWriter(Charsets.UTF_8).use { writer.write(it, header, settings.settings.value, estimateLookback()) }
    }

    private fun rangeOf(filter: TimeFilter): ExportRange {
        val window = filter.window(clock)
        return ExportRange(window.fromMillis?.let(Instant::ofEpochMilli), window.toMillis?.let(Instant::ofEpochMilli), choiceOf(filter))
    }

    private fun choiceOf(filter: TimeFilter): String = filter.toSettingValues().getValue(SettingKeys.MAP_TIME_RANGE) as String

    companion object {
        /** Folder of the cache the share sheet reads from; `res/xml/file_paths.xml` names it. */
        const val EXPORT_DIR = "exports"

    }
}
