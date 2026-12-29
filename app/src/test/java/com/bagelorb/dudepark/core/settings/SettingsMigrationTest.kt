package com.bagelorb.dudepark.core.settings

import com.bagelorb.dudepark.core.testing.TestKind
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

/** The migration framework: one pure function per version step, like the database's. */
@Category(TestKind.Logic::class)
class SettingsMigrationTest {
    private val values: Map<String, JsonElement> = mapOf("a" to JsonPrimitive(1))

    private val identity = SettingsMigration(from = 1) { it }
    private val rename = SettingsMigration(from = 2) { old -> old.mapKeys { (key, _) -> if (key == "a") "b" else key } }

    @Test
    fun theCurrentVersionNeedsNoMigration() {
        assertEquals(values, SettingsMigrations.migrate(1, values, target = 1, steps = emptyList()))
    }

    @Test
    fun anIdentityStepKeepsTheValues() {
        assertEquals(values, SettingsMigrations.migrate(1, values, target = 2, steps = listOf(identity)))
    }

    @Test
    fun stepsRunInOrderFromTheFilesVersion() {
        val migrated = SettingsMigrations.migrate(1, values, target = 3, steps = listOf(rename, identity))

        assertEquals(mapOf<String, JsonElement>("b" to JsonPrimitive(1)), migrated)
    }

    @Test
    fun aFileAlreadyPastAStepSkipsIt() {
        assertEquals(values, SettingsMigrations.migrate(2, values, target = 3, steps = listOf(rename.copy(from = 1), identity.copy(from = 2))))
    }

    @Test
    fun aMissingStepMeansTheFileCannotBeMigrated() {
        assertNull(SettingsMigrations.migrate(1, values, target = 3, steps = listOf(identity)))
    }

    @Test
    fun aNewerFileIsLeftAsItIs() {
        assertEquals(values, SettingsMigrations.migrate(9, values, target = 1, steps = emptyList()))
    }

    @Test
    fun whoOnlyMovedPinsSeesNoGuessesAndTheOldKeyGoes() {
        fun migrate(isOnly: Boolean) = SettingsMigrations.migrate(1, mapOf("pins.onlyMove" to JsonPrimitive(isOnly)) + values, target = 2)

        assertEquals(values + ("pins.showGuesses" to JsonPrimitive(false)), migrate(isOnly = true))
        assertEquals(values, migrate(isOnly = false))
    }

    @Test
    fun whoIsNotToBeAskedAboutGuessesStaysNotAsked() {
        val migrated = SettingsMigrations.migrate(2, mapOf("pins.askOnlyOwn" to JsonPrimitive(false)) + values, target = 3)

        assertEquals(values + ("pins.askAboutGuesses" to JsonPrimitive(false)), migrated)
        assertEquals(values, SettingsMigrations.migrate(2, values, target = 3))
    }
}
