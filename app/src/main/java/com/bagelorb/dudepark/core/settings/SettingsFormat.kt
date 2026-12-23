package com.bagelorb.dudepark.core.settings

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The settings file: `{"version": 1, "values": {"<key>": <value>, ...}}` with only the values that differ from the default.
 * Reading is forgiving (anything unusable is logged and falls back to the default); nothing here throws on bad input.
 */
object SettingsFormat {
    /** The settings of file [text] (null: no file) laid over the defaults. */
    fun read(
        spec: SettingsSpec,
        text: String?,
        log: (String) -> Unit,
        steps: List<SettingsMigration> = SettingsMigrations.STEPS,
    ): Settings =
        if (text == null) Settings.defaults(spec) else readFile(spec, text, log, steps) ?: Settings.defaults(spec)

    /** Like [read], but null (logged) when [text] is not a usable settings file, so a caller can tell. */
    fun readFile(
        spec: SettingsSpec,
        text: String,
        log: (String) -> Unit,
        steps: List<SettingsMigration> = SettingsMigrations.STEPS,
    ): Settings? {
        val values = parseValues(spec, text, log, steps) ?: return null
        return overlay(Settings.defaults(spec), values, log)
    }

    /**
     * [current] with the settings of the data export [text] laid over it, or null if [text] holds no export settings.
     * Only values that differ from the default are applied, and never `map.*`: that is the sender's view state.
     */
    fun readExport(spec: SettingsSpec, text: String, current: Settings, log: (String) -> Unit): Settings? {
        val root = parseRoot(text) ?: return null
        val settings = root["settings"] as? JsonObject ?: return null
        val values = valuesOf(spec, settings, log) ?: return null
        val relevant = values.filter { (key, element) ->
            val def = spec.defOrNull(key)
            // A value that is not valid is kept here, and logged and dropped by the overlay.
            def != null && !key.startsWith(SettingKeys.MAP_PREFIX) &&
                (def.check(jsonToRaw(element)) as? CheckResult.Ok)?.value != def.default
        }
        return overlay(current, relevant, log)
    }

    /**
     * The complete settings of an export's `settings` object over the defaults: every key the file holds, `map.*` included, since
     * it describes what the sender saw. Null (logged) if the object has no usable version and values.
     */
    fun readExportSettings(spec: SettingsSpec, settings: JsonObject, log: (String) -> Unit): Settings? {
        val values = valuesOf(spec, settings, log) ?: return null
        return overlay(Settings.defaults(spec), values, log)
    }

    /** The user file for [settings]. */
    fun write(settings: Settings): String {
        val values = settings.changed().toSortedMap().mapValues { (_, value) -> toJson(value) }
        return JsonObject(mapOf("version" to JsonPrimitive(settings.spec.version), "values" to JsonObject(values))).toString()
    }

    private fun toJson(value: Any?): JsonElement = when (value) {
        null -> JsonNull
        is Boolean -> JsonPrimitive(value)
        is Int -> JsonPrimitive(value)
        is Double -> JsonPrimitive(value)
        else -> JsonPrimitive(value.toString()) // enum and date (ISO)
    }

    private fun parseRoot(text: String): JsonObject? = try {
        Json.parseToJsonElement(text) as? JsonObject
    } catch (expected: SerializationException) {
        // Not JSON; the callers log it. The message quotes the file, so it stays out of the log.
        null
    } catch (expected: StackOverflowError) {
        // The parser recurses once per nested list: a broken or hostile file can use up the stack. Refused like other non-JSON.
        null
    }

    private fun parseValues(
        spec: SettingsSpec,
        text: String,
        log: (String) -> Unit,
        steps: List<SettingsMigration>,
    ): Map<String, JsonElement>? {
        val root = parseRoot(text)
        if (root == null) {
            log("Settings file is not a JSON object; using the defaults")
            return null
        }
        return valuesOf(spec, root, log, steps)
    }

    /** The `values` of a settings object, migrated to the current version; null (logged) if that is impossible. */
    private fun valuesOf(
        spec: SettingsSpec,
        container: JsonObject,
        log: (String) -> Unit,
        steps: List<SettingsMigration> = SettingsMigrations.STEPS,
    ): Map<String, JsonElement>? {
        // Not `intOrNull`: its lexer throws on a string that opens a quote and never closes it.
        val version = (container["version"] as? JsonPrimitive)?.content?.toIntOrNull()
        val values = container["values"] as? JsonObject
        if (version == null || values == null) {
            log("Settings file has no version or values; using the defaults")
            return null
        }
        val migrated = SettingsMigrations.migrate(version, values.toMap(), spec.version, steps)
        if (migrated == null) log("Settings file of version $version cannot be migrated; using the defaults")
        return migrated
    }

    private fun overlay(base: Settings, values: Map<String, JsonElement>, log: (String) -> Unit): Settings {
        val accepted = mutableMapOf<String, Any?>()
        for ((key, element) in values) {
            val def = base.spec.defOrNull(key) ?: continue // removed or newer: ignored
            val raw = jsonToRaw(element)
            when (val checked = def.check(raw)) {
                is CheckResult.Ok -> accepted[key] = checked.value
                is CheckResult.Invalid -> log("Setting $key = $raw ignored: ${checked.reason}")
            }
        }
        return base.withValues(accepted) ?: base
    }
}
