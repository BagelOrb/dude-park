package com.bagelorb.dudepark.core.export

import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.ClassCorrectionRepository
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.ClassCorrection
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.settings.Settings
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.first

/**
 * Writes the export file ([ExportFormat]) as pretty-printed JSON with one record per line, by hand and streaming: the rows are
 * read in chunks of [CHUNK_SIZE] and each chunk is written before the next is read, so memory use doesn't grow with the log.
 * Every record is appended to the output in one call. The layout is fixed byte for byte (golden file test).
 */
class ExportWriter(
    private val locs: LocRepository,
    private val estimates: ActivityEstimateRepository,
    private val parkingMarks: ParkingMarkRepository,
    private val classCorrections: ClassCorrectionRepository,
    private val chunkSize: Int = CHUNK_SIZE,
) {
    /**
     * Writes the file for the log inside `header.range`, with the effective [settings]. The estimates reach [estimateLookback]
     * further back than the range, so the first loc of the range still finds the estimate it belongs to.
     */
    suspend fun write(out: Appendable, header: ExportHeader, settings: Settings, estimateLookback: Duration) {
        val range = header.range
        out.append("{\n")
        out.append("  \"format\": ").appendJsonString(ExportFormat.NAME).append(",\n")
        out.append("  \"formatVersion\": ${ExportFormat.VERSION},\n")
        out.append("  \"exportedAt\": ").appendJsonString(SECONDS.format(header.exportedAt.atZone(header.zone))).append(",\n")
        out.append("  \"app\": {\"versionName\": ").appendJsonString(header.app.versionName)
        out.append(", \"versionCode\": ${header.app.versionCode}, \"commit\": ").appendJsonString(header.app.commit)
        out.append(", \"databaseVersion\": ${header.app.databaseVersion}},\n")
        out.append("  \"device\": {\"model\": ").appendJsonString(header.device.model)
            .append(", \"androidApi\": ${header.device.androidApi}},\n")
        out.append("  \"timeZone\": ").appendJsonString(header.zone.id).append(",\n")
        out.append("  \"range\": {\"from\": ").appendInstantOrNull(range.from, header.zone)
        out.append(", \"to\": ").appendInstantOrNull(range.to, header.zone)
        out.append(", \"choice\": ").appendJsonString(range.choice).append("},\n")
        appendSettings(out, settings)
        out.append("  \"fixes\": [")
        var first = true
        locs.readInChunks(range.window(), chunkSize) { chunk ->
            for (loc in chunk) {
                out.append(record(first, locJson(loc, header.zone)))
                first = false
            }
        }
        out.append(if (first) "],\n" else "\n  ],\n")
        out.append("  \"activityEstimates\": [")
        first = true
        estimates.readInChunks(estimateWindow(range, estimateLookback), chunkSize) { chunk ->
            for (estimate in chunk) {
                out.append(record(first, estimateJson(estimate, header.zone)))
                first = false
            }
        }
        out.append(if (first) "],\n" else "\n  ],\n")
        appendCorrections(out, header)
        out.append("  \"parkingMarks\": [")
        first = true
        parkingMarks.readInChunks(range.window(), chunkSize) { chunk ->
            for (mark in chunk) {
                out.append(record(first, markJson(mark, header.zone)))
                first = false
            }
        }
        out.append(if (first) "]\n" else "\n  ]\n")
        out.append("}\n")
    }

    /** The corrections of some time in the range; without any the key is left out. */
    private suspend fun appendCorrections(out: Appendable, header: ExportHeader) {
        val window = header.range.window()
        val inRange = classCorrections.observeAll().first().filter {
            it.startMillis < (window.toMillis ?: Long.MAX_VALUE) && it.endMillis > (window.fromMillis ?: Long.MIN_VALUE)
        }
        if (inRange.isEmpty()) return
        out.append("  \"classCorrections\": [")
        inRange.forEachIndexed { index, correction -> out.append(record(index == 0, correctionJson(correction, header.zone))) }
        out.append("\n  ],\n")
    }

    private fun appendSettings(out: Appendable, settings: Settings) {
        out.append("  \"settings\": {\"version\": ${settings.spec.version}, \"values\": {")
        settings.spec.defs.forEachIndexed { index, def ->
            out.append(if (index == 0) "\n    " else ",\n    ").appendJsonString(def.key).append(": ")
            when (val value = settings.value(def.key)) {
                null -> out.append("null")
                is Boolean, is Int, is Double -> out.append(value.toString())
                is LocalDate -> out.appendJsonString(value.toString())
                else -> out.appendJsonString(value.toString())
            }
        }
        out.append("\n  }},\n")
    }

    /** One line of an array: a comma after the previous record (none before the first) and the indentation. */
    private fun record(first: Boolean, json: String) = (if (first) "\n    " else ",\n    ") + json

    private fun locJson(loc: Loc, zone: ZoneId): String = buildString {
        append("{\"t\": ").appendJsonString(MILLIS.format(loc.time.atZone(zone)))
        append(", \"lat\": ${loc.latitude}, \"lon\": ${loc.longitude}")
        loc.accuracyMeters?.let { append(", \"acc\": $it") }
        loc.altitudeMeters?.let { append(", \"alt\": $it") }
        loc.speedMetersPerSecond?.let { append(", \"spd\": $it") }
        loc.extra?.speedAccuracyMetersPerSecond?.let { append(", \"speedAccuracy\": $it") }
        loc.bearingDegrees?.let { append(", \"brg\": $it") }
        append(", \"prov\": ").appendJsonString(loc.provider).append('}')
    }

    private fun estimateJson(estimate: ActivityEstimate, zone: ZoneId): String = buildString {
        append("{\"t\": ").appendJsonString(MILLIS.format(estimate.time.atZone(zone)))
        ActivityType.entries.forEach { type -> estimate.confidences[type]?.let { append(", \"${type.exportKey}\": $it") } }
        append('}')
    }

    private fun markJson(mark: ParkingMark, zone: ZoneId): String = buildString {
        append("{\"t\": ").appendJsonString(millis(mark.timeMillis, zone))
        append(", \"lat\": ${mark.latitude}, \"lon\": ${mark.longitude}")
        mark.accuracyMeters?.let { append(", \"acc\": $it") }
        mark.note?.let { append(", \"note\": ").appendJsonString(it) }
        append(", \"created\": ").appendJsonString(millis(mark.createdMillis, zone)).append('}')
    }

    private fun correctionJson(correction: ClassCorrection, zone: ZoneId): String = buildString {
        append("{\"from\": ").appendJsonString(millis(correction.startMillis, zone))
        append(", \"to\": ").appendJsonString(millis(correction.endMillis, zone))
        append(", \"class\": ").appendJsonString(correction.activityClass.exportKey)
        append(", \"created\": ").appendJsonString(millis(correction.createdMillis, zone)).append('}')
    }

    private fun millis(epochMillis: Long, zone: ZoneId) = MILLIS.format(Instant.ofEpochMilli(epochMillis).atZone(zone))

    private fun Appendable.appendInstantOrNull(instant: Instant?, zone: ZoneId): Appendable =
        if (instant == null) append("null") else appendJsonString(MILLIS.format(instant.atZone(zone)))

    companion object {
        /** Rows read per query and held at a time. */
        const val CHUNK_SIZE = 1000

        private val MILLIS = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.ROOT)
        private val SECONDS = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.ROOT)

        /** The window of the estimates written for [range]: the range, started [lookback] earlier. */
        fun estimateWindow(range: ExportRange, lookback: Duration) =
            TimeWindow(range.from?.minus(lookback)?.toEpochMilli(), range.to?.toEpochMilli())
    }
}
