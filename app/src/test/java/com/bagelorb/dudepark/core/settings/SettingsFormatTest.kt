package com.bagelorb.dudepark.core.settings

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reading and writing the user file: overlay on the defaults, and what is dropped. */
class SettingsFormatTest {
    private val spec = SettingsSpec.parse(SettingsSpecTest.DEFAULTS_JSON)
    private val logged = mutableListOf<String>()

    private fun read(text: String?) = SettingsFormat.read(spec, text, log = { logged += it })

    private fun file(values: String, version: Int = 1) = """{"version": $version, "values": {$values}}"""

    @Test
    fun aMissingFileMeansAllDefaults() {
        val settings = read(null)

        assertEquals(60, settings.int("tracking.fixIntervalSeconds"))
        assertTrue(settings.changed().isEmpty())
    }

    @Test
    fun anUnreadableFileMeansAllDefaultsAndIsLogged() {
        val settings = read("{ this is not json")

        assertTrue(settings.changed().isEmpty())
        assertEquals(1, logged.size)
    }

    @Test
    fun aValueInTheFileOverridesItsDefault() {
        val settings = read(file(""""tracking.fixIntervalSeconds": 120, "map.hideInaccurate": false, "detection.significancePercent": 1.5"""))

        assertEquals(120, settings.int("tracking.fixIntervalSeconds"))
        assertFalse(settings.bool("map.hideInaccurate"))
        assertEquals(1.5, settings.double("detection.significancePercent"), 0.0)
        assertEquals(30, settings.int("tracking.backupIntervalMinutes"))
    }

    @Test
    fun anUnknownKeyIsIgnored() {
        val settings = read(file(""""removed.long.ago": 7, "tracking.fixIntervalSeconds": 90"""))

        assertEquals(mapOf<String, Any?>("tracking.fixIntervalSeconds" to 90), settings.changed())
    }

    @Test
    fun aValueOfTheWrongTypeFallsBackToTheDefaultAndIsLogged() {
        val settings = read(file(""""tracking.fixIntervalSeconds": "fast", "map.mergeStationary": 1"""))

        assertEquals(60, settings.int("tracking.fixIntervalSeconds"))
        assertTrue(settings.bool("map.mergeStationary"))
        assertEquals(2, logged.size)
    }

    @Test
    fun aFractionIsNotAnInt() {
        assertEquals(60, read(file(""""tracking.fixIntervalSeconds": 90.5""")).int("tracking.fixIntervalSeconds"))
    }

    @Test
    fun aValueOutsideItsRangeFallsBackToTheDefault() {
        val settings = read(file(""""tracking.fixIntervalSeconds": 9, "detection.maxGapMinutes": 61, "tracking.backupIntervalMinutes": 5"""))

        assertEquals(60, settings.int("tracking.fixIntervalSeconds"))
        assertEquals(5, settings.int("detection.maxGapMinutes"))
        assertEquals(5, settings.int("tracking.backupIntervalMinutes"))
        assertEquals(2, logged.size)
    }

    @Test
    fun anEnumOutsideItsOptionsFallsBackToTheDefault() {
        assertEquals("last24h", read(file(""""map.timeRange": "yesterday"""")).string("map.timeRange"))
        assertEquals("all", read(file(""""map.timeRange": "all"""")).string("map.timeRange"))
    }

    @Test
    fun aDateIsAnIsoStringOrNull() {
        val settings = read(file(""""map.timeRange": "custom", "map.customFirstDay": "2026-03-01", "map.customLastDay": "2026-03-05""""))

        assertEquals(LocalDate.of(2026, 3, 1), settings.date("map.customFirstDay"))
        assertEquals(LocalDate.of(2026, 3, 5), settings.date("map.customLastDay"))
        assertNull(read(file(""""map.customFirstDay": null""")).date("map.customFirstDay"))
    }

    @Test
    fun aMalformedDateFallsBackToTheDefault() {
        val settings = read(file(""""map.customFirstDay": "1 March", "map.customLastDay": "2026-02-30""""))

        assertNull(settings.date("map.customFirstDay"))
        assertNull(settings.date("map.customLastDay"))
    }

    @Test
    fun aFirstDayAfterTheLastDayResetsBothDays() {
        val settings = read(file(""""map.customFirstDay": "2026-03-09", "map.customLastDay": "2026-03-05""""))

        assertNull(settings.date("map.customFirstDay"))
        assertNull(settings.date("map.customLastDay"))
    }

    @Test
    fun oneDayAloneIsKept() {
        assertEquals(LocalDate.of(2026, 3, 9), read(file(""""map.customFirstDay": "2026-03-09"""")).date("map.customFirstDay"))
    }

    @Test
    fun writingKeepsOnlyTheValuesThatDifferFromTheDefault() {
        val settings = read(file(""""tracking.fixIntervalSeconds": 60, "detection.maxGapMinutes": 10, "map.customFirstDay": "2026-03-01""""))

        val text = SettingsFormat.write(settings)

        assertEquals(
            """{"version":1,"values":{"detection.maxGapMinutes":10,"map.customFirstDay":"2026-03-01"}}""",
            text,
        )
    }

    @Test
    fun whatIsWrittenReadsBackTheSame() {
        val original = read(file(""""tracking.fixIntervalSeconds": 15, "detection.significancePercent": 0.5, "map.hideInaccurate": false, "map.timeRange": "custom", "map.customFirstDay": "2026-01-02", "map.customLastDay": "2026-01-03""""))

        assertEquals(original.changed(), read(SettingsFormat.write(original)).changed())
    }

    @Test
    fun anInvalidValueIsNotWrittenBack() {
        val settings = read(file(""""tracking.fixIntervalSeconds": 9, "removed.key": 1"""))

        assertEquals("""{"version":1,"values":{}}""", SettingsFormat.write(settings))
    }

    @Test
    fun anExportCarriesTheSettingsAndAppliesOnlyNonDefaultNonMapValues() {
        val export = """
            {"format": "dudepark-export", "settings": {"version": 1, "values": {
              "tracking.fixIntervalSeconds": 60, "detection.maxGapMinutes": 10, "map.hideInaccurate": false, "map.timeRange": "all"
            }}, "fixes": []}
        """.trimIndent()
        val mine = read(file(""""tracking.fixIntervalSeconds": 30"""))

        val applied = SettingsFormat.readExport(spec, export, mine) { logged += it }

        assertEquals(mapOf<String, Any?>("tracking.fixIntervalSeconds" to 30, "detection.maxGapMinutes" to 10), applied?.changed())
    }

    @Test
    fun aFileThatIsNotAnExportHasNoExportSettings() {
        assertNull(SettingsFormat.readExport(spec, file(""""detection.maxGapMinutes": 10"""), read(null)) { logged += it })
    }

    @Test
    fun aFileFromANewerVersionIsReadByItsKnownKeys() {
        val settings = read(file(""""tracking.fixIntervalSeconds": 90, "future.key": 1""", version = 7))

        assertEquals(90, settings.int("tracking.fixIntervalSeconds"))
    }
}
