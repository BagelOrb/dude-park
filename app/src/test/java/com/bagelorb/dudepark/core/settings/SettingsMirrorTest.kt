package com.bagelorb.dudepark.core.settings

import com.bagelorb.dudepark.core.testing.FakeSettingsDocuments
import com.bagelorb.dudepark.core.testing.FakeSettingsMirror
import com.bagelorb.dudepark.core.testing.InMemorySettingsStore
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The repository hands the text of `settings.json` to the [SettingsMirror] after every change. */
class SettingsMirrorTest {
    private val store = InMemorySettingsStore()
    private val documents = FakeSettingsDocuments()
    private val mirror = FakeSettingsMirror()
    private val logged = mutableListOf<String>()

    private fun repository() = SettingsRepository(testSettingsSpec, store, documents, mirror) { logged += it }

    @Test
    fun setWritesTheMirrorWithTheTextOfTheFile() {
        val repository = repository()

        repository.set("tracking.fixIntervalSeconds", 120)

        assertEquals(listOf("""{"version":1,"values":{"tracking.fixIntervalSeconds":120}}"""), mirror.written)
        assertEquals(store.text, mirror.written.last())
    }

    @Test
    fun resetWritesTheMirror() {
        val repository = repository()
        repository.set("tracking.fixIntervalSeconds", 120)

        repository.reset("tracking.fixIntervalSeconds")

        assertEquals("""{"version":1,"values":{}}""", mirror.written.last())
        assertEquals(store.text, mirror.written.last())
    }

    @Test
    fun resetAllWritesTheMirror() {
        val repository = repository()
        repository.set("tracking.fixIntervalSeconds", 120)

        repository.resetAll()

        assertEquals("""{"version":1,"values":{}}""", mirror.written.last())
        assertEquals(store.text, mirror.written.last())
    }

    @Test
    fun loadingAFileWritesTheMirror() {
        documents.files["content://f"] = """{"version":1,"values":{"detection.maxGapMinutes":9}}"""
        val repository = repository()

        assertEquals(ImportResult.Imported, repository.importFrom("content://f"))

        assertEquals("""{"version":1,"values":{"detection.maxGapMinutes":9}}""", mirror.written.last())
        assertEquals(store.text, mirror.written.last())
    }

    @Test
    fun aFailingMirrorDoesNotMakeSetFail() {
        mirror.failing = true
        val repository = repository()

        assertTrue(repository.set("tracking.fixIntervalSeconds", 120))

        assertEquals(120, repository.settings.value.int("tracking.fixIntervalSeconds"))
        assertEquals("""{"version":1,"values":{"tracking.fixIntervalSeconds":120}}""", store.text)
        assertTrue(logged.any { "mirror" in it })
    }

    @Test
    fun syncMirrorWritesTheCurrentTextWithoutAnyChange() {
        store.text = """{"version":1,"values":{"detection.maxGapMinutes":9}}"""

        repository().syncMirror()

        assertEquals(listOf("""{"version":1,"values":{"detection.maxGapMinutes":9}}"""), mirror.written)
    }

    @Test
    fun flushMirrorSyncsAndWaitsForTheWrite() = runBlocking {
        val repository = repository()

        repository.flushMirror()

        assertEquals(listOf("""{"version":1,"values":{}}"""), mirror.written)
        assertEquals(1, mirror.flushes)
    }

    // --- importText and the fresh-install rule ---

    @Test
    fun importTextReplacesTheSettingsAndWritesFileAndMirror() {
        val repository = repository()
        repository.set("tracking.fixIntervalSeconds", 120)

        val result = repository.importText("""{"version":1,"values":{"detection.maxGapMinutes":9}}""")

        assertEquals(ImportResult.Imported, result)
        assertEquals(60, repository.settings.value.int("tracking.fixIntervalSeconds"))
        assertEquals(9, repository.settings.value.int("detection.maxGapMinutes"))
        assertEquals("""{"version":1,"values":{"detection.maxGapMinutes":9}}""", store.text)
        assertEquals(store.text, mirror.written.last())
    }

    @Test
    fun importTextIgnoresUnknownKeysAndFallsBackOnInvalidValues() {
        val repository = repository()

        val result = repository.importText("""{"version":1,"values":{"no.such.key":1,"tracking.fixIntervalSeconds":9,"detection.maxGapMinutes":9}}""")

        assertEquals(ImportResult.Imported, result)
        assertEquals(60, repository.settings.value.int("tracking.fixIntervalSeconds"))
        assertEquals(9, repository.settings.value.int("detection.maxGapMinutes"))
    }

    @Test
    fun importTextOfUnreadableTextChangesNothing() {
        val repository = repository()
        repository.set("tracking.fixIntervalSeconds", 120)
        val writes = mirror.written.size

        assertEquals(ImportResult.Failed, repository.importText("not json {"))

        assertEquals(120, repository.settings.value.int("tracking.fixIntervalSeconds"))
        assertEquals(writes, mirror.written.size)
    }

    @Test
    fun isReadableTellsAFileFromGarbage() {
        val repository = repository()

        assertTrue(repository.isReadable("""{"version":1,"values":{}}"""))
        assertFalse(repository.isReadable("""{"values":{}}"""))
        assertFalse(repository.isReadable("garbage"))
    }

    @Test
    fun noOverridesIsAFreshInstall() {
        assertFalse(repository().hasOverridesOutsideMap())
    }

    @Test
    fun mapOverridesAloneStillCountAsAFreshInstall() {
        val repository = repository()
        repository.set(SettingKeys.MAP_TIME_RANGE, "last7d")

        assertFalse(repository.hasOverridesOutsideMap())
    }

    @Test
    fun anOverrideOutsideTheMapIsNotAFreshInstall() {
        val repository = repository()
        repository.set("tracking.fixIntervalSeconds", 120)

        assertTrue(repository.hasOverridesOutsideMap())
    }

    @Test
    fun importTextOfAnOlderVersionRunsTheMigrationChain() {
        val specV2 = SettingsSpec(testSettingsSpec.version + 1, testSettingsSpec.defs)
        val rename = SettingsMigration(from = 1) { old -> old.mapKeys { (key, _) -> if (key == "old.gap") "detection.maxGapMinutes" else key } }
        val repository = SettingsRepository(specV2, store, documents, mirror, listOf(rename)) { logged += it }

        val result = repository.importText("""{"version":1,"values":{"old.gap":9}}""")

        assertEquals(ImportResult.Imported, result)
        assertEquals(9, repository.settings.value.int("detection.maxGapMinutes"))
        assertEquals("""{"version":2,"values":{"detection.maxGapMinutes":9}}""", mirror.written.last())
    }
}
