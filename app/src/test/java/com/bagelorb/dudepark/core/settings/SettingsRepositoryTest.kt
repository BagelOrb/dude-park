package com.bagelorb.dudepark.core.settings

import app.cash.turbine.test
import com.bagelorb.dudepark.core.testing.FakeSettingsDocuments
import com.bagelorb.dudepark.core.testing.InMemorySettingsStore
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class SettingsRepositoryTest {
    private val spec = SettingsSpec.parse(SettingsSpecTest.DEFAULTS_JSON)
    private val store = InMemorySettingsStore()
    private val documents = FakeSettingsDocuments()
    private val logged = mutableListOf<String>()

    private fun repository() = testSettingsRepository(store, documents, spec = spec) { logged += it }

    @Test
    fun startsFromTheSavedFile() {
        store.text = """{"version":3,"values":{"detection.maxGapMinutes":9}}"""

        assertEquals(9, repository().settings.value[SettingKeys.MAX_GAP_MINUTES])
    }

    @Test
    fun aSavedFileWithSettingsThatNoLongerExistStillLoads() {
        store.text = """{"version":3,"values":{"map.showLabels":false,"map.showDisagreement":false,"map.showLegend":false}}"""

        val repository = testSettingsRepository(store, documents, spec = testSettingsSpec)

        assertEquals(false, repository.settings.value[SettingKeys.MAP_SHOW_LEGEND])
        assertTrue(store.aside.isEmpty())
    }

    @Test
    fun aSetValueIsPublishedAndSavedToTheFile() = runTest {
        val repository = repository()

        repository.settings.test {
            awaitItem()
            assertTrue(repository.set("tracking.fixIntervalSeconds", 120))
            assertEquals(120, awaitItem()[SettingKeys.LOC_INTERVAL_SECONDS])
        }
        assertEquals("""{"version":3,"values":{"tracking.fixIntervalSeconds":120}}""", store.text)
    }

    @Test
    fun aValueThatIsNotValidIsRefusedAndChangesNothing() {
        val repository = repository()

        assertFalse(repository.set("tracking.fixIntervalSeconds", 9))
        assertFalse(repository.set("no.such.key", 1))
        assertEquals(0, store.writes)
        assertEquals(60, repository.settings.value[SettingKeys.LOC_INTERVAL_SECONDS])
    }

    @Test
    fun settingTheDefaultDropsTheValueFromTheFile() {
        val repository = repository()
        repository.set("detection.maxGapMinutes", 9)

        repository.set("detection.maxGapMinutes", 5)

        assertEquals("""{"version":3,"values":{}}""", store.text)
    }

    @Test
    fun updateAppliesSeveralValuesAtOnceOrNone() = runTest {
        val repository = repository()

        repository.settings.test {
            awaitItem()
            assertFalse(repository.update(mapOf("detection.maxGapMinutes" to 9, "detection.accuracyLimitMeters" to 1)))
            assertTrue(repository.update(mapOf("map.customFirstDay" to LocalDate.of(2026, 3, 1), "map.customLastDay" to LocalDate.of(2026, 3, 2))))
            val next = awaitItem()
            assertEquals(LocalDate.of(2026, 3, 2), next[SettingKeys.MAP_CUSTOM_LAST_DAY])
            assertEquals(5, next[SettingKeys.MAX_GAP_MINUTES])
        }
    }

    @Test
    fun resetBringsOneValueBackToItsDefault() {
        val repository = repository()
        repository.set("detection.maxGapMinutes", 9)
        repository.set("map.mergeStationary", false)

        repository.reset("detection.maxGapMinutes")

        assertEquals(mapOf<String, Any?>("map.mergeStationary" to false), repository.settings.value.changed())
    }

    @Test
    fun resetAllBringsEveryValueBackToItsDefault() {
        val repository = repository()
        repository.set("detection.maxGapMinutes", 9)
        repository.set("map.mergeStationary", false)

        repository.resetAll()

        assertTrue(repository.settings.value.changed().isEmpty())
        assertEquals("""{"version":3,"values":{}}""", store.text)
    }

    @Test
    fun exportWritesTheUserFileToTheChosenDocument() {
        val repository = repository()
        repository.set("detection.maxGapMinutes", 9)

        assertTrue(repository.exportTo("content://picked"))

        assertEquals("""{"version":3,"values":{"detection.maxGapMinutes":9}}""", documents.files["content://picked"])
    }

    @Test
    fun importingASettingsFileReplacesTheValues() {
        val repository = repository()
        repository.set("map.mergeStationary", false)
        documents.files["content://f"] = """{"version":3,"values":{"detection.maxGapMinutes":9}}"""

        assertEquals(ImportResult.Imported, repository.importFrom("content://f"))

        assertEquals(mapOf<String, Any?>("detection.maxGapMinutes" to 9), repository.settings.value.changed())
        assertEquals("""{"version":3,"values":{"detection.maxGapMinutes":9}}""", store.text)
    }

    @Test
    fun importingAnExportAppliesOnlyNonDefaultValuesAndNeverMapKeys() {
        val repository = repository()
        repository.set("tracking.fixIntervalSeconds", 30)
        documents.files["content://e"] = """
            {"format":"dudepark-export","settings":{"version":3,"values":{
              "tracking.fixIntervalSeconds":60,"detection.maxGapMinutes":9,"map.mergeStationary":false}},"fixes":[]}
        """.trimIndent()

        assertEquals(ImportResult.Imported, repository.importFrom("content://e"))

        assertEquals(
            mapOf<String, Any?>("tracking.fixIntervalSeconds" to 30, "detection.maxGapMinutes" to 9),
            repository.settings.value.changed(),
        )
    }

    @Test
    fun aFileThatIsNeitherChangesNothing() {
        val repository = repository()
        repository.set("detection.maxGapMinutes", 9)
        documents.files["content://x"] = """{"hello": "world"}"""
        documents.files["content://y"] = "not json at all"

        assertEquals(ImportResult.Failed, repository.importFrom("content://x"))
        assertEquals(ImportResult.Failed, repository.importFrom("content://y"))
        assertEquals(ImportResult.Failed, repository.importFrom("content://missing"))

        assertEquals(9, repository.settings.value[SettingKeys.MAX_GAP_MINUTES])
    }
}
