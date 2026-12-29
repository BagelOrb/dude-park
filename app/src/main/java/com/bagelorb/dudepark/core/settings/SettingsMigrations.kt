package com.bagelorb.dudepark.core.settings

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/** The step that turns the values of a file of version [from] into those of version `from + 1`. Pure; each step has a test. */
data class SettingsMigration(val from: Int, val migrate: (Map<String, JsonElement>) -> Map<String, JsonElement>)

object SettingsMigrations {
    /** The version-by-version steps of the real format; version 1 is the first. */
    val STEPS: List<SettingsMigration> = listOf(
        SettingsMigration(from = 1, ::hideGuessesInsteadOfOnlyMoving),
        SettingsMigration(from = 2, ::askAboutGuesses),
    )

    /** Who wanted no pins but those of the vehicles they added sees no guesses. */
    private fun hideGuessesInsteadOfOnlyMoving(values: Map<String, JsonElement>): Map<String, JsonElement> {
        val rest = values - "pins.onlyMove"
        return if (values["pins.onlyMove"] == JsonPrimitive(true)) rest + ("pins.showGuesses" to JsonPrimitive(false)) else rest
    }

    /** Only the key got another name. */
    private fun askAboutGuesses(values: Map<String, JsonElement>): Map<String, JsonElement> =
        values - "pins.askOnlyOwn" + listOfNotNull(values["pins.askOnlyOwn"]?.let { "pins.askAboutGuesses" to it })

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
