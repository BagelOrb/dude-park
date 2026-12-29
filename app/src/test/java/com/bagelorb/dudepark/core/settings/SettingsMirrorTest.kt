package com.bagelorb.dudepark.core.settings

import com.bagelorb.dudepark.core.testing.FakeSettingsDocuments
import com.bagelorb.dudepark.core.testing.FakeSettingsMirror
import com.bagelorb.dudepark.core.testing.InMemorySettingsStore
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** The repository hands the text of `settings.json` to the [SettingsMirror] after every change. */
@Category(TestKind.Logic::class)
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

        assertEquals(listOf("""{"version":3,"values":{"tracking.fixIntervalSeconds":120}}"""), mirror.written)
        assertEquals(store.text, mirror.written.last())
    }

    @Test
    fun resetWritesTheMirror() {
        val repository = repository()
        repository.set("tracking.fixIntervalSeconds", 120)

        repository.reset("tracking.fixIntervalSeconds")

        assertEquals("""{"version":3,"values":{}}""", mirror.written.last())
        assertEquals(store.text, mirror.written.last())
    }

    @Test
    fun resetAllWritesTheMirror() {
        val repository = repository()
        repository.set("tracking.fixIntervalSeconds", 120)

        repository.resetAll()

        assertEquals("""{"version":3,"values":{}}""", mirror.written.last())
        assertEquals(store.text, mirror.written.last())
    }

    @Test
    fun loadingAFileWritesTheMirror() {
        documents.files["content://f"] = """{"version":3,"values":{"detection.maxGapMinutes":9}}"""
        val repository = repository()

        assertEquals(ImportResult.Imported, repository.importFrom("content://f"))

        assertEquals("""{"version":3,"values":{"detection.maxGapMinutes":9}}""", mirror.written.last())
        assertEquals(store.text, mirror.written.last())
    }

    @Test
    fun aFailingMirrorDoesNotMakeSetFail() {
        mirror.failing = true
        val repository = repository()

        assertTrue(repository.set("tracking.fixIntervalSeconds", 120))

        assertEquals(120, repository.settings.value[SettingKeys.LOC_INTERVAL_SECONDS])
        assertEquals("""{"version":3,"values":{"tracking.fixIntervalSeconds":120}}""", store.text)
        assertTrue(logged.any { "mirror" in it })
    }

    @Test
    fun syncMirrorWritesTheCurrentTextWithoutAnyChange() {
        store.text = """{"version":3,"values":{"detection.maxGapMinutes":9}}"""

        repository().syncMirror()

        assertEquals(listOf("""{"version":3,"values":{"detection.maxGapMinutes":9}}"""), mirror.written)
    }

    @Test
    fun flushMirrorSyncsAndWaitsForTheWrite() = runBlocking {
        val repository = repository()

        repository.flushMirror()

        assertEquals(listOf("""{"version":3,"values":{}}"""), mirror.written)
        assertEquals(1, mirror.flushes)
    }

    // --- readText, replaceAll and the fresh-install rule ---

    @Test
    fun replaceAllWithAReadTextReplacesTheSettingsAndWritesFileAndMirror() {
        val repository = repository()
        repository.set("tracking.fixIntervalSeconds", 120)

        repository.replaceAll(checkNotNull(repository.readText("""{"version":3,"values":{"detection.maxGapMinutes":9}}""")))

        assertEquals(60, repository.settings.value[SettingKeys.LOC_INTERVAL_SECONDS])
        assertEquals(9, repository.settings.value[SettingKeys.MAX_GAP_MINUTES])
        assertEquals("""{"version":3,"values":{"detection.maxGapMinutes":9}}""", store.text)
        assertEquals(store.text, mirror.written.last())
    }

    @Test
    fun readTextIgnoresUnknownKeysAndFallsBackOnInvalidValues() {
        val repository = repository()

        repository.replaceAll(checkNotNull(repository.readText("""{"version":3,"values":{"no.such.key":1,"tracking.fixIntervalSeconds":9,"detection.maxGapMinutes":9}}""")))

        assertEquals(60, repository.settings.value[SettingKeys.LOC_INTERVAL_SECONDS])
        assertEquals(9, repository.settings.value[SettingKeys.MAX_GAP_MINUTES])
    }

    @Test
    fun readTextOfUnreadableTextIsNullAndChangesNothing() {
        val repository = repository()
        repository.set("tracking.fixIntervalSeconds", 120)
        val writes = mirror.written.size

        assertNull(repository.readText("not json {"))

        assertEquals(120, repository.settings.value[SettingKeys.LOC_INTERVAL_SECONDS])
        assertEquals(writes, mirror.written.size)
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
    fun readTextOfAnOlderVersionRunsTheMigrationChain() {
        val nextSpec = SettingsSpec(testSettingsSpec.version + 1, testSettingsSpec.defs)
        val rename = SettingsMigration(from = testSettingsSpec.version) { old -> old.mapKeys { (key, _) -> if (key == "old.gap") "detection.maxGapMinutes" else key } }
        val repository = SettingsRepository(nextSpec, store, documents, mirror, listOf(rename)) { logged += it }

        repository.replaceAll(checkNotNull(repository.readText("""{"version":3,"values":{"old.gap":9}}""")))

        assertEquals(9, repository.settings.value[SettingKeys.MAX_GAP_MINUTES])
        assertEquals("""{"version":4,"values":{"detection.maxGapMinutes":9}}""", mirror.written.last())
    }
}
