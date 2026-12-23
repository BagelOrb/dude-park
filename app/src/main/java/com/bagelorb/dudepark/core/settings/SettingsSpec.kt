package com.bagelorb.dudepark.core.settings

import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

enum class SettingType(val jsonName: String) {
    Int("int"),
    Double("double"),
    Bool("bool"),
    Date("date"),
    Enum("enum"),
}

/** The outcome of checking one value against a definition: the typed value, or why it is not acceptable. */
sealed interface CheckResult {
    /** [value] is an `Int`, `Double`, `Boolean`, `String` (enum) or `LocalDate?` (date), by [SettingType]. */
    data class Ok(val value: Any?) : CheckResult

    data class Invalid(val reason: String) : CheckResult
}

/** One setting of `defaults.json`: its key, type, unit, default, range (or options) and group. */
data class SettingDef(
    val key: String,
    val type: SettingType,
    val unit: String?,
    val default: Any?,
    val min: Double?,
    val max: Double?,
    val options: List<String>,
    val group: String,
) {
    /** Checks [raw] (a Kotlin number, boolean, string or null, or a `LocalDate`) against the type and range of this setting. */
    fun check(raw: Any?): CheckResult = when (type) {
        SettingType.Int -> checkInt(raw)
        SettingType.Double -> checkDouble(raw)
        SettingType.Bool -> if (raw is Boolean) CheckResult.Ok(raw) else invalid("not true or false")
        SettingType.Enum -> if (raw is String && raw in options) CheckResult.Ok(raw) else invalid("not one of $options")
        SettingType.Date -> checkDate(raw)
    }

    private fun checkInt(raw: Any?): CheckResult =
        if (raw is Int || raw is Long) inRange((raw as Number).toLong().toDouble()) { raw.toInt() } else invalid("not a whole number")

    private fun checkDouble(raw: Any?): CheckResult =
        if (raw is Number && raw.toDouble().isFinite()) inRange(raw.toDouble()) { raw.toDouble() } else invalid("not a number")

    private fun checkDate(raw: Any?): CheckResult = when (raw) {
        null -> CheckResult.Ok(null)
        is LocalDate -> inYears(raw)
        is String -> try {
            inYears(LocalDate.parse(raw))
        } catch (e: DateTimeParseException) {
            invalid("not a yyyy-MM-dd date")
        }
        else -> invalid("not a date")
    }

    private fun inYears(date: LocalDate): CheckResult =
        if (date.year in DATE_YEARS) CheckResult.Ok(date) else invalid("not in the years $DATE_YEARS")

    private fun invalid(reason: String) = CheckResult.Invalid(reason)

    private fun inRange(number: Double, value: () -> Any): CheckResult {
        val isTooLow = min != null && number < min
        val isTooHigh = max != null && number > max
        return if (isTooLow || isTooHigh) {
            invalid("outside $min..$max")
        } else {
            CheckResult.Ok(value())
        }
    }

    private companion object {
        /**
         * The years of a date setting: those the date picker can show (it throws on others), and far inside what
         * converts to epoch milliseconds.
         */
        val DATE_YEARS = 1900..2100
    }
}

/** The parsed `defaults.json`: every setting with its constraints. The only place a default value is written down. */
class SettingsSpec(val version: Int, val defs: List<SettingDef>) {
    private val byKey = defs.associateBy { it.key }

    init {
        require(byKey.size == defs.size) { "Duplicate key in the settings definitions" }
        defs.forEach { def ->
            require(def.check(def.default) is CheckResult.Ok) { "Default of ${def.key} is not valid: ${def.default}" }
        }
    }

    fun defOrNull(key: String): SettingDef? = byKey[key]

    fun def(key: String): SettingDef = byKey[key] ?: throw IllegalArgumentException("Unknown setting $key")

    companion object {
        /** Throws [IllegalArgumentException] when the file is malformed: it ships with the app, so that is a bug, not user input. */
        fun parse(text: String): SettingsSpec {
            val root = try {
                Json.parseToJsonElement(text).jsonObject
            } catch (e: IllegalArgumentException) {
                // Not JSON (a SerializationException is one of these) or not an object.
                throw IllegalArgumentException("defaults.json is not a JSON object", e)
            }
            val version = root["version"]?.jsonPrimitive?.int
            val settings = root["settings"]?.jsonArray
            requireNotNull(version) { "defaults.json has no version" }
            requireNotNull(settings) { "defaults.json has no settings" }
            return SettingsSpec(version, settings.map { parseDef(it.jsonObject) })
        }

        private fun parseDef(json: JsonObject): SettingDef {
            fun text(name: String) = json[name]?.jsonPrimitive?.takeIf { it.isString }?.content
            val key = requireNotNull(text("key")) { "A setting has no key" }
            val typeName = text("type")
            val type = requireNotNull(SettingType.entries.firstOrNull { it.jsonName == typeName }) { "$key has an unknown type $typeName" }
            val options = (json["options"] as? JsonArray)?.map { it.jsonPrimitive.content } ?: emptyList()
            val min = json.number("min")
            val max = json.number("max")
            val raw = jsonToRaw(json["default"] ?: JsonNull)
            val checked = SettingDef(key, type, null, null, min, max, options, "").check(raw)
            require(checked is CheckResult.Ok) { "Default of $key is not valid: $raw" }
            val group = requireNotNull(text("group")) { "$key has no group" }
            return SettingDef(key, type, text("unit"), checked.value, min, max, options, group)
        }

        private fun JsonObject.number(name: String): Double? = this[name]?.jsonPrimitive?.doubleOrNull
    }
}

/** A JSON value as the plain Kotlin value [SettingDef.check] takes: null, `String`, `Boolean`, `Long` or `Double`. */
internal fun jsonToRaw(element: JsonElement): Any? {
    val primitive = element as? JsonPrimitive ?: return Unit // an object or array is never valid
    return when {
        primitive is JsonNull -> null
        primitive.isString -> primitive.content
        primitive.booleanOrNull != null -> primitive.booleanOrNull
        primitive.longOrNull != null -> primitive.longOrNull
        else -> primitive.doubleOrNull ?: Unit
    }
}
