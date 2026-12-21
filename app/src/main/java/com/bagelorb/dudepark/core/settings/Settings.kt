package com.bagelorb.dudepark.core.settings

import java.time.LocalDate

/**
 * An immutable set of values, one per setting of the [spec] (a default where nothing is set), with a typed accessor per type.
 * A wrong key or type is a bug in the caller and throws; values come in through [withValues], which checks them.
 */
class Settings private constructor(val spec: SettingsSpec, private val values: Map<String, Any?>) {
    fun int(key: String): Int = typed(key, SettingType.Int) as Int

    fun double(key: String): Double = typed(key, SettingType.Double) as Double

    fun bool(key: String): Boolean = typed(key, SettingType.Bool) as Boolean

    /** The value of an enum setting. */
    fun string(key: String): String = typed(key, SettingType.Enum) as String

    fun date(key: String): LocalDate? = typed(key, SettingType.Date) as LocalDate?

    /** The value of any setting, as its type's Kotlin value. */
    fun value(key: String): Any? = values.getValue(spec.def(key).key)

    fun isDefault(key: String): Boolean = value(key) == spec.def(key).default

    /** The values that differ from the default: what the user file holds. */
    fun changed(): Map<String, Any?> = values.filter { (key, value) -> value != spec.def(key).default }

    /** These settings with [changes] applied, or null if one is unknown or not valid (nothing is applied then). */
    fun withValues(changes: Map<String, Any?>): Settings? {
        val next = values.toMutableMap()
        for ((key, raw) in changes) {
            val def = spec.defOrNull(key) ?: return null
            val checked = def.check(raw) as? CheckResult.Ok ?: return null
            next[key] = checked.value
        }
        return Settings(spec, normalized(spec, next))
    }

    override fun equals(other: Any?) = other is Settings && other.spec === spec && other.values == values

    override fun hashCode() = values.hashCode()

    override fun toString() = "Settings($values)"

    private fun typed(key: String, type: SettingType): Any? {
        require(spec.def(key).type == type) { "$key is not a ${type.jsonName} setting" }
        return values.getValue(key)
    }

    companion object {
        fun defaults(spec: SettingsSpec): Settings = Settings(spec, normalized(spec, spec.defs.associate { it.key to it.default }))

        /** The first custom day after the last one makes no range: both go back to their default. */
        private fun normalized(spec: SettingsSpec, values: Map<String, Any?>): Map<String, Any?> {
            val first = values[SettingKeys.MAP_CUSTOM_FIRST_DAY] as? LocalDate
            val last = values[SettingKeys.MAP_CUSTOM_LAST_DAY] as? LocalDate
            if (first == null || last == null || first <= last) return values
            return values + mapOf(
                SettingKeys.MAP_CUSTOM_FIRST_DAY to spec.def(SettingKeys.MAP_CUSTOM_FIRST_DAY).default,
                SettingKeys.MAP_CUSTOM_LAST_DAY to spec.def(SettingKeys.MAP_CUSTOM_LAST_DAY).default,
            )
        }
    }
}
