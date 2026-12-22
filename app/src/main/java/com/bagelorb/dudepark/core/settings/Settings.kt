package com.bagelorb.dudepark.core.settings

import java.time.LocalDate

/**
 * An immutable set of values, one per setting of the [spec] (a default where nothing is set). Code reads one with its
 * [SettingKey], as the key's type; the generic Settings screen reads any by name with [value]. An unknown name is a bug in the
 * caller and throws; values come in through [withValues], which checks them.
 */
class Settings private constructor(val spec: SettingsSpec, private val values: Map<String, Any?>) {
    /** The value of the setting of [key]. */
    @Suppress("UNCHECKED_CAST") // the key's type is that of its definition: `SettingKeysTest` checks it
    operator fun <T> get(key: SettingKey<T>): T = value(key.name) as T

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

    companion object {
        fun defaults(spec: SettingsSpec): Settings = Settings(spec, normalized(spec, spec.defs.associate { it.key to it.default }))

        /** The first custom day after the last one makes no range: both go back to their default. */
        private fun normalized(spec: SettingsSpec, values: Map<String, Any?>): Map<String, Any?> {
            val first = values[SettingKeys.MAP_CUSTOM_FIRST_DAY.name] as? LocalDate
            val last = values[SettingKeys.MAP_CUSTOM_LAST_DAY.name] as? LocalDate
            if (first == null || last == null || first <= last) return values
            return values + mapOf(
                SettingKeys.MAP_CUSTOM_FIRST_DAY.name to spec.def(SettingKeys.MAP_CUSTOM_FIRST_DAY.name).default,
                SettingKeys.MAP_CUSTOM_LAST_DAY.name to spec.def(SettingKeys.MAP_CUSTOM_LAST_DAY.name).default,
            )
        }
    }
}
