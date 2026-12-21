package com.bagelorb.dudepark.core.export

import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsRepository
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeImportStore
import com.bagelorb.dudepark.core.testing.FakeLocationFixRepository
import com.bagelorb.dudepark.core.testing.FakeSettingsDocuments
import com.bagelorb.dudepark.core.testing.InMemorySettingsStore
import com.bagelorb.dudepark.core.testing.aFix
import com.bagelorb.dudepark.core.testing.anExportHeader
import com.bagelorb.dudepark.core.testing.exportTestSettings
import com.bagelorb.dudepark.core.testing.exportTestSpec
import java.io.IOException
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Own or imported: what the map reads, with the settings that go with it. */
@OptIn(ExperimentalCoroutinesApi::class)
class DataSourceTest {
    private val ownFixes = FakeLocationFixRepository()
    private val ownEstimates = FakeActivityEstimateRepository()
    private val settingsStore = InMemorySettingsStore()
    private val documents = FakeSettingsDocuments()

    // My settings: the interval is 90 s and the map shows the last 7 days.
    private val ownSettings = SettingsRepository(exportTestSpec, settingsStore, documents) { }.also {
        it.update(mapOf("tracking.fixIntervalSeconds" to 90, SettingKeys.MAP_TIME_RANGE to "last7d"))
    }
    private val store = FakeImportStore()
    private val logged = mutableListOf<String>()

    private fun TestScope.dataSource() = DataSource(
        ownFixes, ownEstimates, ownSettings, store, ExportReader(exportTestSpec) { logged += it }, documents,
        displayName = { uri -> uri.substringAfterLast('/') }, log = { logged += it },
        scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)), dispatcher = UnconfinedTestDispatcher(testScheduler),
    )

    private suspend fun exportText(vararg fixes: LocationFix): String {
        val log = FakeLocationFixRepository().also { repo -> fixes.forEach { repo.save(it) } }
        return StringBuilder().also {
            ExportWriter(log, FakeActivityEstimateRepository()).write(it, anExportHeader(), exportTestSettings(), Duration.ZERO)
        }.toString()
    }

    private val theirFix = aFix(latitude = 10.0, time = Instant.parse("2026-03-29T01:00:00Z"))
    private val myFix = aFix(latitude = 50.0, time = Instant.parse("2026-03-29T02:00:00Z"))

    @Test
    fun itStartsOnMyOwnData() = runTest {
        ownFixes.save(myFix)
        val source = dataSource()

        assertEquals(DataView.Own, source.view.value)
        assertEquals(listOf(myFix), source.fixes.observeAll().first())
        assertEquals(90, source.settings.settings.value.int("tracking.fixIntervalSeconds"))
    }

    @Test
    fun anOldImportFileIsDeletedWhenTheAppStartsSoItDoesNotSurviveAColdStart() = runTest {
        dataSource()

        assertEquals(1, store.filesDeleted)
    }

    @Test
    fun anImportStartedBeforeTheStartupDeleteHasFinishedWaitsForItAndSurvives() = runTest {
        documents.files["content://x/a.json"] = exportText(theirFix)
        store.deleteGate = kotlinx.coroutines.CompletableDeferred()
        val source = dataSource()

        val opening = async { source.open("content://x/a.json") }
        runCurrent()
        assertEquals(0, store.imports)

        store.deleteGate?.complete(Unit)
        assertEquals(OpenResult.Opened, opening.await())
        assertEquals(listOf("delete", "import"), store.events)
    }

    @Test
    fun openingAnExportShowsItsFixesInsteadOfMine() = runTest {
        ownFixes.save(myFix)
        documents.files["content://x/failure.json"] = exportText(theirFix)
        val source = dataSource()

        val result = source.open("content://x/failure.json")

        assertEquals(OpenResult.Opened, result)
        assertEquals(listOf(theirFix), source.fixes.observeAll().first())
        assertEquals(1, source.fixes.observeCount().first())
        assertEquals(listOf(myFix), ownFixes.observeAll().first())
    }

    @Test
    fun theViewNamesTheFileTheDeviceAndTheRange() = runTest {
        documents.files["content://x/failure.json"] = exportText(theirFix)
        val source = dataSource()

        source.open("content://x/failure.json")

        val view = source.view.value as DataView.Imported
        assertEquals("failure.json", view.info.fileName)
        assertEquals("SM-S731B", view.info.deviceModel)
        assertEquals(anExportHeader().range, view.info.range)
        assertEquals(anExportHeader().zone, view.info.zone)
    }

    @Test
    fun closingGoesBackToMyDataAndDeletesTheImport() = runTest {
        ownFixes.save(myFix)
        documents.files["content://x/a.json"] = exportText(theirFix)
        val source = dataSource()
        source.open("content://x/a.json")
        val filesDeletedBefore = store.filesDeleted

        source.close()

        assertEquals(DataView.Own, source.view.value)
        assertEquals(listOf(myFix), source.fixes.observeAll().first())
        assertEquals(filesDeletedBefore + 1, store.filesDeleted)
        assertEquals(1, store.closedLogs.size)
    }

    @Test
    fun openingASecondExportReplacesTheFirstAndReleasesIt() = runTest {
        documents.files["content://x/a.json"] = exportText(theirFix)
        documents.files["content://x/b.json"] = exportText(myFix, theirFix)
        val source = dataSource()
        source.open("content://x/a.json")

        source.open("content://x/b.json")

        assertEquals(2, source.fixes.observeCount().first())
        assertEquals("b.json", (source.view.value as DataView.Imported).info.fileName)
        assertEquals(1, store.closedLogs.size)
    }

    @Test
    fun aFileThatCannotBeReadChangesNothing() = runTest {
        val source = dataSource()

        assertEquals(OpenResult.Unreadable, source.open("content://x/missing.json"))
        assertEquals(DataView.Own, source.view.value)
        assertEquals(0, store.imports)
    }

    @Test
    fun aFileOfAnotherFormatIsRefusedAndChangesNothing() = runTest {
        documents.files["content://x/a.json"] = """{"version": 1, "values": {}}"""
        val source = dataSource()

        assertEquals(OpenResult.NotAnExport, source.open("content://x/a.json"))
        assertEquals(DataView.Own, source.view.value)
        assertEquals(0, store.imports)
    }

    @Test
    fun aNewerFormatVersionIsRefusedAndTheOpenImportStays() = runTest {
        documents.files["content://x/a.json"] = exportText(theirFix)
        documents.files["content://x/new.json"] = """{"format": "dudepark-export", "formatVersion": 9}"""
        val source = dataSource()
        source.open("content://x/a.json")

        assertEquals(OpenResult.TooNew(fileVersion = 9, supportedVersion = 1), source.open("content://x/new.json"))
        assertEquals("a.json", (source.view.value as DataView.Imported).info.fileName)
        assertEquals(listOf(theirFix), source.fixes.observeAll().first())
    }

    @Test
    fun garbageIsRefusedWithAReason() = runTest {
        documents.files["content://x/a.json"] = "garbage"
        val source = dataSource()

        assertTrue(source.open("content://x/a.json") is OpenResult.Invalid)
        assertEquals(DataView.Own, source.view.value)
    }

    @Test
    fun aFailureWhileWritingTheImportKeepsThePreviousOne() = runTest {
        documents.files["content://x/a.json"] = exportText(theirFix)
        documents.files["content://x/b.json"] = exportText(myFix)
        val source = dataSource()
        source.open("content://x/a.json")
        store.failure = IOException("disk full")

        assertEquals(OpenResult.Failed, source.open("content://x/b.json"))
        assertEquals("a.json", (source.view.value as DataView.Imported).info.fileName)
        assertEquals(listOf(theirFix), source.fixes.observeAll().first())
        assertTrue(store.closedLogs.isEmpty())
    }

    @Test
    fun whileViewingTheFilesSettingsApplyInMemoryAndTheMapShowsTheWholeImport() = runTest {
        documents.files["content://x/a.json"] = exportText(theirFix)
        val source = dataSource()

        source.open("content://x/a.json")

        val effective = source.settings.settings.value
        assertEquals(30, effective.int("tracking.fixIntervalSeconds")) // the sender's
        assertEquals("all", effective.string(SettingKeys.MAP_TIME_RANGE)) // the import is already the sender's range
    }

    @Test
    fun viewingNeverWritesMySettings() = runTest {
        documents.files["content://x/a.json"] = exportText(theirFix)
        val source = dataSource()
        val writesBefore = settingsStore.writes
        val textBefore = settingsStore.text

        source.open("content://x/a.json")
        source.settings.set("tracking.fixIntervalSeconds", 120)
        source.setUseMySettings(true)
        source.close()

        assertEquals(writesBefore, settingsStore.writes)
        assertEquals(textBefore, settingsStore.text)
        assertEquals(90, ownSettings.settings.value.int("tracking.fixIntervalSeconds"))
    }

    @Test
    fun aChangeWhileViewingAppliesToTheViewOnly() = runTest {
        documents.files["content://x/a.json"] = exportText(theirFix)
        val source = dataSource()
        source.open("content://x/a.json")

        source.settings.set("detection.significancePercent", 10.0)

        assertEquals(10.0, source.settings.settings.value.double("detection.significancePercent"), 0.0)
        assertEquals(5.0, ownSettings.settings.value.double("detection.significancePercent"), 0.0)
    }

    @Test
    fun aChangeWhileNotViewingGoesToMySettings() = runTest {
        val source = dataSource()

        source.settings.set("tracking.fixIntervalSeconds", 120)

        assertEquals(120, ownSettings.settings.value.int("tracking.fixIntervalSeconds"))
        assertEquals(120, source.settings.settings.value.int("tracking.fixIntervalSeconds"))
    }

    @Test
    fun useMySettingsSwitchesTheViewToMyValuesAndBack() = runTest {
        documents.files["content://x/a.json"] = exportText(theirFix)
        val source = dataSource()
        source.open("content://x/a.json")

        source.setUseMySettings(true)
        assertEquals(90, source.settings.settings.value.int("tracking.fixIntervalSeconds"))
        assertEquals("all", source.settings.settings.value.string(SettingKeys.MAP_TIME_RANGE))
        assertTrue((source.view.value as DataView.Imported).useMySettings)

        source.setUseMySettings(false)
        assertEquals(30, source.settings.settings.value.int("tracking.fixIntervalSeconds"))
        assertFalse((source.view.value as DataView.Imported).useMySettings)
    }

    @Test
    fun switchingTheSettingsDoesNotReloadTheData() = runTest {
        documents.files["content://x/a.json"] = exportText(theirFix)
        val source = dataSource()
        source.open("content://x/a.json")
        val before = (source.view.value as DataView.Imported).log

        source.setUseMySettings(true)

        assertTrue(before === (source.view.value as DataView.Imported).log)
    }

    @Test
    fun anExportWithUnusableSettingsViewsWithMySettings() = runTest {
        documents.files["content://x/a.json"] = exportText(theirFix).replace("\"settings\": {\"version\": 1,", "\"settings\": {\"version\": 0,")
        val source = dataSource()

        source.open("content://x/a.json")

        val view = source.view.value as DataView.Imported
        assertFalse(view.info.hasFileSettings)
        assertTrue(view.useMySettings)
        assertEquals(90, source.settings.settings.value.int("tracking.fixIntervalSeconds"))
    }

    @Test
    fun afterClosingTheSettingsAreMineAgainIncludingTheirTimeRange() = runTest {
        documents.files["content://x/a.json"] = exportText(theirFix)
        val source = dataSource()
        source.open("content://x/a.json")

        source.close()

        assertEquals("last7d", source.settings.settings.value.string(SettingKeys.MAP_TIME_RANGE))
        assertNull(source.view.value.let { (it as? DataView.Imported) })
    }
}
