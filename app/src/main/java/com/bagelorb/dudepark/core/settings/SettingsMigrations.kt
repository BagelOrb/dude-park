package com.bagelorb.dudepark.core.settings

import kotlinx.serialization.json.JsonElement

/** The step that turns the values of a file of version [from] into those of version `from + 1`. Pure; each step has a test. */
data class SettingsMigration(val from: Int, val migrate: (Map<String, JsonElement>) -> Map<String, JsonElement>)

object SettingsMigrations {
    /** The version-by-version steps of the real format. Version 1 is the first, so there are none yet. */
    val STEPS: List<SettingsMigration> = emptyList()

    /**
     * The [values] of a file of [fromVersion] as version [target] means them, or null when a step is missing.
     * A file from a newer version is returned as it is: its unknown keys are ignored later.
     */
    fun migrate(
        fromVersion: Int,
        values: Map<String, JsonElement>,
        target: Int,
        steps: List<SettingsMigration> = STEPS,
    ): Map<String, JsonElement>? {
        var current = values
        for (version in fromVersion until target) {
            val step = steps.firstOrNull { it.from == version } ?: return null
            current = step.migrate(current)
        }
        return current
    }
}
