package com.bagelorb.dudepark.core.export

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.ClassCorrection
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.LocExtra
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.SettingsFormat
import com.bagelorb.dudepark.core.settings.SettingsSpec
import java.time.DateTimeException
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeParseException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** What reading an export file gave. Nothing is applied here: a refusal changes nothing. */
sealed interface ExportReadResult {
    data class Ok(val file: ExportFile) : ExportReadResult

    /** Valid JSON, but not a Dude Park export (`format` is missing or another name). */
    data object NotAnExport : ExportReadResult

    /** An export of a newer format version than this app reads. */
    data class TooNew(val fileVersion: Int, val supportedVersion: Int) : ExportReadResult

    /** Not JSON, cut off, or a record that can't be read; [detail] says where, in English, for the log and for support. */
    data class Invalid(val detail: String) : ExportReadResult
}

/**
 * Reads an export file ([ExportFormat]) written by this or an older app. Every record is checked: a file with one bad record is
 * refused as a whole, because a partial map would pass as the sender's. Reading holds the whole file in memory (a day is about
 * 0.3 MB). The settings are read with the [spec] of this app: unknown keys and invalid values are dropped and logged.
 */
class ExportReader(private val spec: SettingsSpec, private val log: (String) -> Unit) {
    fun read(text: String): ExportReadResult {
        val root = try {
            Json.parseToJsonElement(text)
        } catch (e: SerializationException) {
            return ExportReadResult.Invalid("not valid JSON: ${e.message?.lineSequence()?.firstOrNull()}")
        } catch (expected: StackOverflowError) {
            // The parser recurses once per nested list: a broken or hostile file can use up the stack.
            return ExportReadResult.Invalid("not valid JSON: nested too deeply")
        }
        return if (root is JsonObject) read(root) else ExportReadResult.Invalid("not a JSON object")
    }

    private fun read(root: JsonObject): ExportReadResult {
        if (root.text("format") != ExportFormat.NAME) return ExportReadResult.NotAnExport
        val version = (root["formatVersion"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
            ?: return ExportReadResult.Invalid("formatVersion is missing or not a number")
        return when {
            version > ExportFormat.VERSION -> ExportReadResult.TooNew(version, ExportFormat.VERSION)
            version < 1 -> ExportReadResult.Invalid("formatVersion $version does not exist")
            else -> readRecords(root)
        }
    }

    private fun readRecords(root: JsonObject): ExportReadResult = try {
        ExportReadResult.Ok(
            ExportFile(
                header = header(root),
                settings = (root["settings"] as? JsonObject)?.let { SettingsFormat.readExportSettings(spec, it, log) },
                locs = records(root, "fixes", required = true, ::locOf),
                estimates = records(root, "activityEstimates", required = false, ::estimateOf),
                parkingMarks = records(root, "parkingMarks", required = false, ::markOf),
                classCorrections = records(root, "classCorrections", required = false, ::correctionOf),
            ),
        )
    } catch (e: InvalidExport) {
        ExportReadResult.Invalid(e.message.orEmpty())
    }

    private class InvalidExport(message: String, cause: Throwable?) : Exception(message, cause)

    private fun fail(message: String, cause: Throwable? = null): Nothing = throw InvalidExport(message, cause)

    private fun header(root: JsonObject): ExportHeader {
        val app = root["app"] as? JsonObject
        val device = root["device"] as? JsonObject
        val range = root["range"] as? JsonObject
        return ExportHeader(
            exportedAt = root.time("exportedAt", "header") ?: fail("exportedAt is missing"),
            app = ExportApp(
                versionName = app?.text("versionName") ?: UNKNOWN,
                versionCode = app?.int("versionCode") ?: 0,
                commit = app?.text("commit") ?: UNKNOWN,
                databaseVersion = app?.int("databaseVersion") ?: 0,
            ),
            device = ExportDevice(device?.text("model") ?: UNKNOWN, device?.int("androidApi") ?: 0),
            zone = zone(root.text("timeZone") ?: fail("timeZone is missing")),
            range = ExportRange(range?.time("from", "range"), range?.time("to", "range"), range?.text("choice") ?: UNKNOWN),
        )
    }

    private fun zone(id: String): ZoneId = try {
        ZoneId.of(id)
    } catch (e: DateTimeException) {
        fail("timeZone $id is not a zone", e)
    }

    private fun <T> records(root: JsonObject, key: String, required: Boolean, parse: (String, JsonObject) -> T): List<T> {
        val element = root[key]
        if (element == null || element is JsonNull) return if (required) fail("$key is missing") else emptyList()
        val array = element as? JsonArray ?: fail("$key is not a list")
        return array.mapIndexed { index, record ->
            parse("$key[$index]", record as? JsonObject ?: fail("$key[$index] is not an object"))
        }
    }

    private fun locOf(where: String, record: JsonObject) = Loc(
        latitude = record.double("lat") ?: fail("$where has no valid \"lat\""),
        longitude = record.double("lon") ?: fail("$where has no valid \"lon\""),
        accuracyMeters = record.float("acc", where),
        altitudeMeters = record.double("alt"),
        speedMetersPerSecond = record.float("spd", where),
        bearingDegrees = record.float("brg", where),
        time = record.time("t", where) ?: fail("$where has no \"t\""),
        provider = record.text("prov") ?: UNKNOWN,
        // Extra info never fails a file: whatever is not a usable number is absent.
        extra = LocExtra.of(record.number("speedAccuracy")?.content?.toFloatOrNull()),
    )

    private fun estimateOf(where: String, record: JsonObject) = ActivityEstimate(
        time = record.time("t", where) ?: fail("$where has no \"t\""),
        confidences = ActivityType.entries.mapNotNull { type -> record.int(type.exportKey)?.let { type to it } }.toMap(),
    )

    private fun markOf(where: String, record: JsonObject): ParkingMark {
        val time = record.time("t", where) ?: fail("$where has no \"t\"")
        return ParkingMark(
            0,
            time.toEpochMilli(),
            record.double("lat") ?: fail("$where has no valid \"lat\""),
            record.double("lon") ?: fail("$where has no valid \"lon\""),
            record.text("note"), (record.time("created", where) ?: time).toEpochMilli(),
            record.float("acc", where),
        )
    }

    private fun correctionOf(where: String, record: JsonObject): ClassCorrection {
        val from = record.time("from", where) ?: fail("$where has no \"from\"")
        val to = record.time("to", where) ?: fail("$where has no \"to\"")
        val name = record.text("class")
        return ClassCorrection(
            0, from.toEpochMilli(), to.toEpochMilli(),
            ActivityClass.entries.firstOrNull { it.exportKey == name } ?: fail("$where has no valid \"class\""),
            (record.time("created", where) ?: to).toEpochMilli(),
        )
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.number(key: String): JsonPrimitive? = (this[key] as? JsonPrimitive)?.takeUnless { it.isString || it is JsonNull }

    private fun JsonObject.int(key: String): Int? = number(key)?.intOrNull

    private fun JsonObject.double(key: String): Double? = number(key)?.content?.toDoubleOrNull()?.takeIf { it.isFinite() }

    /** Parsed from the text itself, not through a double, so a written float comes back as the same float. */
    private fun JsonObject.float(key: String, where: String): Float? {
        val primitive = number(key) ?: return null
        return primitive.content.toFloatOrNull()?.takeIf { it.isFinite() } ?: fail("$where has an invalid \"$key\"")
    }

    private fun JsonObject.time(key: String, where: String): Instant? {
        val element = this[key]
        if (element == null || element is JsonNull) return null
        val text = (element as? JsonPrimitive)?.takeIf { it.isString }?.content ?: fail("$where has an invalid \"$key\"")
        return try {
            // Times are stored as epoch milliseconds: one that doesn't fit fails here, not later.
            OffsetDateTime.parse(text).toInstant().also { it.toEpochMilli() }
        } catch (e: DateTimeParseException) {
            fail("$where has an invalid \"$key\": $text", e)
        } catch (e: ArithmeticException) {
            fail("$where has an invalid \"$key\": $text", e)
        }
    }

    private companion object {
        const val UNKNOWN = "unknown"
    }
}
