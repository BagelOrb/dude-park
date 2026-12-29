package com.bagelorb.dudepark.core.export

import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.SettingsFormat
import com.bagelorb.dudepark.core.settings.timeFilterOf
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.Random
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Test
import org.junit.experimental.categories.Category

/**
 * Whatever a settings file or an export holds, the parsers answer with their handled failure (the defaults, a refusal) or with
 * values the app can use: nothing is thrown. Deterministic: the same damaged texts every run.
 */
@Category(TestKind.Logic::class)
class ParserFuzzTest {
    private val spec = testSettingsSpec
    private val reader = ExportReader(spec) { }
    private val clock = Clock.fixed(Instant.parse("2026-12-21T17:30:00Z"), ZoneId.of("Europe/Amsterdam"))

    private val settingsFile = """{"version": 1, "values": {"map.timeRange": "custom", "map.customFirstDay": "2026-12-01",
        "map.customLastDay": "2026-12-20", "tracking.fixIntervalSeconds": 90}}"""

    private val export = """{"format": "dudepark-export", "formatVersion": 2, "exportedAt": "2026-12-21T18:30:00+01:00",
        "app": {"versionName": "1", "versionCode": 1, "commit": "a", "databaseVersion": 5}, "device": {"model": "m", "androidApi": 35},
        "timeZone": "Europe/Amsterdam", "range": {"from": null, "to": "2026-12-21T18:30:00+01:00", "choice": "all"},
        "settings": $settingsFile,
        "fixes": [{"t": "2026-12-21T17:00:00Z", "lat": 52.0, "lon": 4.0, "acc": 5.0, "alt": 1.0, "spd": 1.0, "brg": 1.0, "prov": "fused"}],
        "activityEstimates": [{"t": "2026-12-21T17:00:00Z", "still": 90}],
        "labels": [{"start": "2026-12-21T16:00:00Z", "end": "2026-12-21T17:00:00Z", "class": "VEHICLE", "note": "n"}],
        "parkingMarks": [{"t": "2026-12-21T17:00:00Z", "lat": 52.0, "lon": 4.0, "note": "n"}]}"""

    /** JSON texts put in place of each value: wrong types, huge numbers, odd strings, deep nesting and no JSON at all. */
    private val oddValues = listOf(
        "null", "true", "0", "-1", "1.5", "2147483648", "9223372036854775808", "1e999", "-1e999", "-", "1e", "abc", "",
        """""""", """"\""""", """"\"1"""", """"1\""""", """"\\"""", """"\u0000"""", """"1"""", """"NaN"""", """"Infinity"""",
        """"+999999999-01-01"""", """"-999999999-12-31"""", """"+999999999-01-01T00:00:00Z"""", """"2026-13-40"""",
        "[]", "{}", "[[[[1]]]]", """{"a": {}}""", "[".repeat(DEEP), "[".repeat(DEEP) + "]".repeat(DEEP), """{"a":""".repeat(DEEP),
    )

    private val damage = listOf("", "{", "}", "[", "]", ",", ":", "\"", "\\", "\\u12", "x", "-", "9999999999999999999")

    /** [text] with each of its values in turn replaced by each odd one, cut off at every length, and damaged at random places. */
    private fun damaged(text: String): Sequence<String> = sequence {
        val root = Json.parseToJsonElement(text)
        for (marked in marked(root)) {
            for (odd in oddValues) yield(marked.toString().replace("\"$MARK\"", odd))
        }
        yieldAll(oddValues)
        for (length in text.indices) yield(text.take(length))
        val random = Random(1)
        repeat(RANDOM_DAMAGES) {
            val at = random.nextInt(text.length)
            yield(text.substring(0, at) + damage[random.nextInt(damage.size)] + text.substring(at + random.nextInt(2)))
        }
    }

    /** One copy of [element] per value in it, with that value marked. */
    private fun marked(element: JsonElement): List<JsonElement> = listOf(JsonPrimitive(MARK)) + when (element) {
        is JsonObject -> element.flatMap { (key, value) -> marked(value).map { JsonObject(element + (key to it)) } }
        is JsonArray -> element.indices.flatMap { i -> marked(element[i]).map { JsonArray(element.toMutableList().also { list -> list[i] = it }) } }
        else -> emptyList()
    }

    /** What the app does with loaded settings right away. */
    private fun use(settings: Settings) {
        timeFilterOf(settings).window(clock)
        settings[SettingKeys.LOC_INTERVAL_SECONDS]
    }

    @Test
    fun noSettingsTextMakesTheReadersThrow() {
        val current = Settings.defaults(spec)
        for (text in damaged(settingsFile)) {
            use(SettingsFormat.read(spec, text, log = { }))
            SettingsFormat.readExport(spec, """{"settings": $text}""", current) { }?.let(::use)
        }
    }

    @Test
    fun noExportTextMakesTheReadersThrow() {
        val current = Settings.defaults(spec)
        for (text in damaged(export)) {
            (reader.read(text) as? ExportReadResult.Ok)?.file?.settings?.let(::use)
            SettingsFormat.readExport(spec, text, current) { }?.let(::use)
        }
    }

    private companion object {
        const val MARK = "@@"
        const val DEEP = 20_000
        const val RANDOM_DAMAGES = 3_000
    }
}
