package com.bagelorb.dudepark.scenario

import com.bagelorb.dudepark.core.export.ExportApp
import com.bagelorb.dudepark.core.export.ExportDevice
import com.bagelorb.dudepark.core.export.ExportHeader
import com.bagelorb.dudepark.core.export.ExportRange
import com.bagelorb.dudepark.core.export.ExportReadResult
import com.bagelorb.dudepark.core.export.ExportReader
import com.bagelorb.dudepark.core.export.ExportWriter
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeClassCorrectionRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** A recording with what really happened. [by] says of each period of [truth] how it was travelled ("bus"); empty when nobody noted it. */
class TrueRecording(val recording: Recording, val truth: List<TruePeriod>, val by: List<String> = emptyList())

/**
 * An export file that the app opens, with one key more that it ignores: `truth`, a list of `{"from", "to", "class"}`. Real tracks with
 * known classes come in the same form, with a `by` in each period (scripts/geolife.py).
 */
suspend fun exportText(track: TrueRecording): String {
    val locs = FakeLocRepository().also { log -> track.recording.locs.forEach { log.save(it) } }
    val estimates = FakeActivityEstimateRepository().also { log -> track.recording.estimates.forEach { log.save(it) } }
    val header = ExportHeader(
        exportedAt = track.recording.locs.last().time,
        app = ExportApp("made-up", 0, "made-up", 0),
        device = ExportDevice("made-up", 0),
        zone = ZoneOffset.UTC,
        range = ExportRange(null, null, "all"),
    )
    val settings = checkNotNull(Settings.defaults(testSettingsSpec).withValues(mapOf("map.timeRange" to "all")))
    val text = StringBuilder().also { ExportWriter(locs, estimates, FakeParkingMarkRepository(), FakeClassCorrectionRepository()).write(it, header, settings, Duration.ZERO) }
    val truth = track.truth.joinToString(",\n    ") {
        """{"from": "${Instant.ofEpochMilli(it.startMillis)}", "to": "${Instant.ofEpochMilli(it.endMillis)}", "class": "${it.activityClass}"}"""
    }
    return text.toString().trimEnd().removeSuffix("}").trimEnd() + ",\n  \"truth\": [\n    $truth\n  ]\n}\n"
}

/** Reads what [exportText] or the converter of real tracks wrote, through the reader of the app. */
fun readTrueRecording(text: String): TrueRecording {
    val file = (ExportReader(testSettingsSpec) { }.read(text) as? ExportReadResult.Ok)?.file ?: error("Not an export file")
    val periods = Json.parseToJsonElement(text).jsonObject.getValue("truth").jsonArray.map { it.jsonObject }
    val truth = periods.map {
        fun millis(key: String) = Instant.parse(it.getValue(key).jsonPrimitive.content).toEpochMilli()
        TruePeriod(millis("from"), millis("to"), ActivityClass.valueOf(it.getValue("class").jsonPrimitive.content))
    }
    return TrueRecording(Recording(file.locs, file.estimates), truth, periods.mapNotNull { it["by"]?.jsonPrimitive?.content })
}

/** One day in the report. */
class ReportItem(val name: String, val about: String, val track: TrueRecording, val found: List<ActivityPeriod>)

/** Writes a web page that shows the truth of each day beside what the app makes of it. */
fun writeReport(to: File, title: String, items: List<ReportItem>) {
    val data = buildJsonArray { items.forEach { item -> addJsonObject { putItem(item) } } }
    val template = checkNotNull(ReportItem::class.java.getResource("/scenario/report.html")).readText()
    // "</" would end the script that the data stands in.
    to.writeText(template.replace("{{title}}", title).replace("{{data}}", data.toString().replace("</", "<\\/")))
}

private fun JsonObjectBuilder.putItem(item: ReportItem) {
    put("name", item.name)
    put("about", item.about)
    put("right", compare(item.track.truth, item.found).rightPercent)
    mapOf("truth" to item.track.truth, "found" to item.found).forEach { (key, periods) ->
        putJsonArray(key) {
            periods.forEach { period ->
                addJsonArray {
                    add(period.startMillis)
                    add(period.endMillis)
                    add(period.activityClass.name)
                }
            }
        }
    }
    putJsonArray("locs") {
        item.track.recording.locs.forEach { loc ->
            addJsonArray {
                add(loc.time.toEpochMilli())
                add(loc.latitude)
                add(loc.longitude)
            }
        }
    }
}
