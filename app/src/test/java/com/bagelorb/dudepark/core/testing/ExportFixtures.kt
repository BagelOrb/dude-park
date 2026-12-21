package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.export.ExportApp
import com.bagelorb.dudepark.core.export.ExportDevice
import com.bagelorb.dudepark.core.export.ExportHeader
import com.bagelorb.dudepark.core.export.ExportRange
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.SettingsSpec
import java.time.Instant
import java.time.ZoneId

/** A small settings definition of its own, so export tests don't change when the app gets a new setting. */
val exportTestSpec: SettingsSpec = SettingsSpec.parse(
    """
    {"version": 1, "settings": [
      {"key": "tracking.fixIntervalSeconds", "type": "int", "unit": "s", "default": 60, "min": 10, "max": 3600, "group": "tracking"},
      {"key": "detection.significancePercent", "type": "double", "default": 5.0, "min": 0.1, "max": 20, "group": "detection"},
      {"key": "map.timeRange", "type": "enum", "default": "last24h", "options": ["today", "last24h", "last7d", "all", "custom"], "group": "map"},
      {"key": "map.customFirstDay", "type": "date", "default": null, "group": "map"}
    ]}
    """.trimIndent(),
)

/** The settings of the golden file: the defaults of [exportTestSpec] with the fix interval changed to 30 s. */
fun exportTestSettings(): Settings = checkNotNull(Settings.defaults(exportTestSpec).withValues(mapOf("tracking.fixIntervalSeconds" to 30)))

/** The header of the golden file. */
fun anExportHeader(
    zone: ZoneId = ZoneId.of("Europe/Amsterdam"),
    range: ExportRange = ExportRange(Instant.parse("2026-03-28T23:00:00Z"), Instant.parse("2026-03-29T23:00:00Z"), "custom"),
) = ExportHeader(
    exportedAt = Instant.parse("2026-12-21T17:30:00Z"),
    app = ExportApp(versionName = "0.2-66822f2", versionCode = 1036427, commit = "66822f2", databaseVersion = 2),
    device = ExportDevice(model = "SM-S731B", androidApi = 35),
    zone = zone,
    range = range,
)
