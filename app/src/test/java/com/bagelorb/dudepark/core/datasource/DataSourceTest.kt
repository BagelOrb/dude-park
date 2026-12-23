package com.bagelorb.dudepark.core.datasource

import com.bagelorb.dudepark.core.data.OwnData
import com.bagelorb.dudepark.core.export.ExportRange
import com.bagelorb.dudepark.core.export.ExportReader
import com.bagelorb.dudepark.core.export.ExportWriter
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsRepository
import com.bagelorb.dudepark.core.settings.SettingsSpec
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeImportStore
import com.bagelorb.dudepark.core.testing.FakeLabelRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.FakeSettingsDocuments
import com.bagelorb.dudepark.core.testing.InMemorySettingsStore
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.anExportHeader
import com.bagelorb.dudepark.core.testing.exportTestSettings
import com.bagelorb.dudepark.core.testing.exportTestSpec
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import java.io.IOException
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Own or imported: what the map reads, with the settings that go with it. */
@OptIn(ExperimentalCoroutinesApi::class)
class DataSourceTest {
    private val ownLocs = FakeLocRepository()
    private val ownEstimates = FakeActivityEstimateRepository()
    private val ownLabels = FakeLabelRepository()
    private val ownMarks = FakeParkingMarkRepository()
    private var viewChanges = 0
    private val settingsStore = InMemorySettingsStore()
    private val documents = FakeSettingsDocuments()

    // My settings: the interval is 90 s and the map shows the last 7 days.
    private val ownSettings = testSettingsRepository(settingsStore, documents, spec = exportTestSpec).also {
        it.update(mapOf("tracking.fixIntervalSeconds" to 90, SettingKeys.MAP_TIME_RANGE.name to "last7d"))
    }
    private val store = FakeImportStore()
    private val logged = mutableListOf<String>()

    private fun TestScope.dataSource(mine: SettingsRepository = ownSettings, spec: SettingsSpec = exportTestSpec) = DataSource(
        OwnData(ownLocs, ownEstimates, ownLabels, ownMarks, mine), store, ExportReader(spec) { logged += it }, documents,
        displayName = { uri -> uri.substringAfterLast('/') }, log = { logged += it },
        scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)), dispatcher = UnconfinedTestDispatcher(testScheduler),
        onViewChanged = { viewChanges++ },
    )

    private suspend fun exportText(vararg locs: Loc): String {
        val log = FakeLocRepository().also { repo -> locs.forEach { repo.save(it) } }
        return StringBuilder().also {
            ExportWriter(log, FakeActivityEstimateRepository(), FakeLabelRepository(), FakeParkingMarkRepository()).write(it, anExportHeader(), exportTestSettings(), Duration.ZERO)
        }.toString()
    }

    private val theirLoc = aLoc(latitude = 10.0, time = Instant.parse("2026-03-29T01:00:00Z"))
    private val myLoc = aLoc(latitude = 50.0, time = Instant.parse("2026-03-29T02:00:00Z"))

    @Test
    fun itStartsOnMyOwnData() = runTest {
        ownLocs.save(myLoc)
        val source = dataSource()

        assertEquals(DataView.Own, source.view.value)
        assertEquals(listOf(myLoc), source.locs.observeAll().first())
        assertEquals(90, source.settings.settings.value[SettingKeys.LOC_INTERVAL_SECONDS])
    }

    @Test
    fun anOldImportFileIsDeletedWhenTheAppStartsSoItDoesNotSurviveAColdStart() = runTest {
        dataSource()

        assertEquals(1, store.filesDeleted)
    }

    @Test
    fun anImportStartedBeforeTheStartupDeleteHasFinishedWaitsForItAndSurvives() = runTest {
        documents.files["content://x/a.json"] = exportText(theirLoc)
        store.deleteGate = kotlinx.coroutines.CompletableDeferred()
        val source = dataSource()

        val opening = async { source.open("content://x/a.json") }
        runCurrent()
        assertEquals(0, store.imports)

        store.deleteGate?.complete(Unit)
        assertEquals(OpenResult.Opened, opening.await())
        assertEquals(listOf("delete", "import"), store.events)
    }

    private suspend fun exportTextWith(label: Label, mark: ParkingMark): String {
        val labels = FakeLabelRepository().also { it.add(label) }
        val marks = FakeParkingMarkRepository().also { it.addMark(mark) }
        return StringBuilder().also {
            ExportWriter(FakeLocRepository(), FakeActivityEstimateRepository(), labels, marks).write(it, anExportHeader(range = ExportRange(null, null, "all")), exportTestSettings(), Duration.ZERO)
        }.toString()
    }

    private val theirLabel = Label(1, 1_000_000, 1_600_000, LabelClass.VEHICLE, null, 0, 0)
    private val theirMark = ParkingMark(1, 1_300_000, 52.0, 5.0, "p", 0)

    @Test
    fun openingAnExportShowsTheSendersLabelsAndParkingMarksInsteadOfMine() = runTest {
        ownLabels.add(theirLabel.copy(id = 9, labelClass = LabelClass.STILL))
        documents.files["content://x/l.json"] = exportTextWith(theirLabel, theirMark)
        val source = dataSource()

        source.open("content://x/l.json")

        assertEquals(listOf(LabelClass.VEHICLE), source.labels.observeBetween(TimeWindow(null, null)).first().map { it.labelClass })
        assertEquals(1, source.labels.observeCount().first())
        assertEquals(listOf(52.0), source.parkingMarks.observeBetween(TimeWindow(null, null)).first().map { it.latitude })
    }

    @Test
    fun closingTheImportShowsMyLabelsAgain() = runTest {
        ownLabels.add(theirLabel.copy(id = 9, labelClass = LabelClass.STILL))
        documents.files["content://x/l.json"] = exportTextWith(theirLabel, theirMark)
        val source = dataSource()
        source.open("content://x/l.json")

        source.close()

        assertEquals(listOf(LabelClass.STILL), source.labels.observeBetween(TimeWindow(null, null)).first().map { it.labelClass })
    }

    @Test
    fun openingAndClosingAnImportEachTellTheEditorToDropItsHistory() = runTest {
        documents.files["content://x/l.json"] = exportTextWith(theirLabel, theirMark)
        val source = dataSource()

        source.open("content://x/l.json")
        assertEquals(1, viewChanges)
        source.close()
        assertEquals(2, viewChanges)
    }

    @Test
    fun theViewedDataIsReadOnlyExactlyWhileAnExportIsOpen() = runTest {
        documents.files["content://x/l.json"] = exportTextWith(theirLabel, theirMark)
        val source = dataSource()
        val viewed: ViewedData = source

        assertFalse(viewed.readOnly.first())
        source.open("content://x/l.json")
        assertTrue(viewed.readOnly.first())
        source.close()
        assertFalse(viewed.readOnly.first())
    }

    @Test
    fun aRefusedFileDoesNotTouchTheEditorHistory() = runTest {
        documents.files["content://x/bad.json"] = "not json"
        val source = dataSource()

        source.open("content://x/bad.json")

        assertEquals(0, viewChanges)
    }

    @Test
    fun theLogKeyIsNullForMyDataAndNewForEachOpenedExport() = runTest {
        documents.files["content://x/a.json"] = exportText(theirLoc)
        val source = dataSource()
        assertNull(source.current.value.logKey)

        source.open("content://x/a.json")
        val first = source.current.value.logKey
        source.setUseMySettings(true)
        assertSame(first, source.current.value.logKey)
        source.open("content://x/a.json")
        assertNotEquals(first, source.current.value.logKey)
        source.close()

        assertNull(source.current.value.logKey)
    }

    @Test
    fun openingAnExportShowsItsLocsInsteadOfMine() = runTest {
        ownLocs.save(myLoc)
        documents.files["content://x/failure.json"] = exportText(theirLoc)
        val source = dataSource()

        val result = source.open("content://x/failure.json")

        assertEquals(OpenResult.Opened, result)
        assertEquals(listOf(theirLoc), source.locs.observeAll().first())
        assertEquals(1, source.locs.observeCount().first())
        assertEquals(listOf(myLoc), ownLocs.observeAll().first())
    }

    @Test
    fun theViewNamesTheFileTheDeviceAndTheRange() = runTest {
        documents.files["content://x/failure.json"] = exportText(theirLoc)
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
        ownLocs.save(myLoc)
        documents.files["content://x/a.json"] = exportText(theirLoc)
        val source = dataSource()
        source.open("content://x/a.json")
        val filesDeletedBefore = store.filesDeleted

        source.close()

        assertEquals(DataView.Own, source.view.value)
        assertEquals(listOf(myLoc), source.locs.observeAll().first())
        assertEquals(filesDeletedBefore + 1, store.filesDeleted)
        assertEquals(1, store.closedLogs.size)
    }

    @Test
    fun openingASecondExportReplacesTheFirstAndReleasesIt() = runTest {
        documents.files["content://x/a.json"] = exportText(theirLoc)
        documents.files["content://x/b.json"] = exportText(myLoc, theirLoc)
        val source = dataSource()
        source.open("content://x/a.json")

        source.open("content://x/b.json")

        assertEquals(2, source.locs.observeCount().first())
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
        documents.files["content://x/a.json"] = exportText(theirLoc)
        documents.files["content://x/new.json"] = """{"format": "dudepark-export", "formatVersion": 9}"""
        val source = dataSource()
        source.open("content://x/a.json")

        assertEquals(OpenResult.TooNew(fileVersion = 9, supportedVersion = 2), source.open("content://x/new.json"))
        assertEquals("a.json", (source.view.value as DataView.Imported).info.fileName)
        assertEquals(listOf(theirLoc), source.locs.observeAll().first())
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
        documents.files["content://x/a.json"] = exportText(theirLoc)
        documents.files["content://x/b.json"] = exportText(myLoc)
        val source = dataSource()
        source.open("content://x/a.json")
        store.failure = IOException("disk full")

        assertEquals(OpenResult.Failed, source.open("content://x/b.json"))
        assertEquals("a.json", (source.view.value as DataView.Imported).info.fileName)
        assertEquals(listOf(theirLoc), source.locs.observeAll().first())
        assertTrue(store.closedLogs.isEmpty())
    }

    @Test
    fun whileViewingTheFilesSettingsApplyInMemoryAndTheMapShowsTheWholeImport() = runTest {
        documents.files["content://x/a.json"] = exportText(theirLoc)
        val source = dataSource()

        source.open("content://x/a.json")

        val effective = source.settings.settings.value
        assertEquals(30, effective[SettingKeys.LOC_INTERVAL_SECONDS]) // the sender's
        assertEquals("all", effective[SettingKeys.MAP_TIME_RANGE]) // the import is already the sender's range
    }

    @Test
    fun viewingNeverWritesMySettings() = runTest {
        documents.files["content://x/a.json"] = exportText(theirLoc)
        val source = dataSource()
        val writesBefore = settingsStore.writes
        val textBefore = settingsStore.text

        source.open("content://x/a.json")
        source.settings.set("tracking.fixIntervalSeconds", 120)
        source.setUseMySettings(true)
        source.close()

        assertEquals(writesBefore, settingsStore.writes)
        assertEquals(textBefore, settingsStore.text)
        assertEquals(90, ownSettings.settings.value[SettingKeys.LOC_INTERVAL_SECONDS])
    }

    @Test
    fun aChangeWhileViewingAppliesToTheViewOnly() = runTest {
        documents.files["content://x/a.json"] = exportText(theirLoc)
        val source = dataSource()
        source.open("content://x/a.json")

        source.settings.set("detection.significancePercent", 10.0)

        assertEquals(10.0, source.settings.settings.value[SettingKeys.SIGNIFICANCE_PERCENT], 0.0)
        assertEquals(5.0, ownSettings.settings.value[SettingKeys.SIGNIFICANCE_PERCENT], 0.0)
    }

    @Test
    fun aChangeWhileNotViewingGoesToMySettings() = runTest {
        val source = dataSource()

        source.settings.set("tracking.fixIntervalSeconds", 120)

        assertEquals(120, ownSettings.settings.value[SettingKeys.LOC_INTERVAL_SECONDS])
        assertEquals(120, source.settings.settings.value[SettingKeys.LOC_INTERVAL_SECONDS])
    }

    @Test
    fun useMySettingsSwitchesTheViewToMyValuesAndBack() = runTest {
        documents.files["content://x/a.json"] = exportText(theirLoc)
        val source = dataSource()
        source.open("content://x/a.json")

        source.setUseMySettings(true)
        assertEquals(90, source.settings.settings.value[SettingKeys.LOC_INTERVAL_SECONDS])
        assertEquals("all", source.settings.settings.value[SettingKeys.MAP_TIME_RANGE])
        assertTrue((source.view.value as DataView.Imported).useMySettings)

        source.setUseMySettings(false)
        assertEquals(30, source.settings.settings.value[SettingKeys.LOC_INTERVAL_SECONDS])
        assertFalse((source.view.value as DataView.Imported).useMySettings)
    }

    @Test
    fun switchingTheSettingsDoesNotReloadTheData() = runTest {
        documents.files["content://x/a.json"] = exportText(theirLoc)
        val source = dataSource()
        source.open("content://x/a.json")
        val before = (source.view.value as DataView.Imported).log

        source.setUseMySettings(true)

        assertTrue(before === (source.view.value as DataView.Imported).log)
    }

    @Test
    fun anExportWithUnusableSettingsViewsWithMySettings() = runTest {
        documents.files["content://x/a.json"] = exportText(theirLoc).replace("\"settings\": {\"version\": 1,", "\"settings\": {\"version\": 0,")
        val source = dataSource()

        source.open("content://x/a.json")

        val view = source.view.value as DataView.Imported
        assertFalse(view.info.hasFileSettings)
        assertTrue(view.useMySettings)
        assertEquals(90, source.settings.settings.value[SettingKeys.LOC_INTERVAL_SECONDS])
    }

    @Test
    fun afterClosingTheSettingsAreMineAgainIncludingTheirTimeRange() = runTest {
        documents.files["content://x/a.json"] = exportText(theirLoc)
        val source = dataSource()
        source.open("content://x/a.json")

        source.close()

        assertEquals("last7d", source.settings.settings.value[SettingKeys.MAP_TIME_RANGE])
        assertNull(source.view.value.let { (it as? DataView.Imported) })
    }

    @Test
    fun whileAnImportIsOpenParkingMarkWritesAreRefusedAndMineStayUntouched() = runTest {
        val mine = ownMarks.add(5, 1.0, 1.0, "mine")!! // the sender's mark has the same id
        documents.files["content://x/l.json"] = exportTextWith(theirLabel, theirMark)
        val source = dataSource()
        source.open("content://x/l.json")

        assertNull(source.parkingMarks.add(6, 2.0, 2.0, null))
        assertFalse(source.parkingMarks.move(mine.id, 9, 9.0, 9.0))
        assertFalse(source.parkingMarks.setNote(mine.id, "theirs"))
        assertFalse(source.parkingMarks.delete(mine.id))
        assertEquals(listOf(mine), ownMarks.observeBetween(TimeWindow(null, null)).first())

        source.close()
        assertTrue(source.parkingMarks.delete(mine.id))
    }

    @Test
    fun anOpenedExportShowsItsDataEvenWhenTheSenderOrIHadItOff() = runTest {
        val mine = testSettingsRepository(overrides = mapOf(SettingKeys.MAP_SHOW_RAW_DATA.name to false))
        documents.files["content://x/a.json"] = StringBuilder().also {
            ExportWriter(FakeLocRepository(), FakeActivityEstimateRepository(), FakeLabelRepository(), FakeParkingMarkRepository())
                .write(it, anExportHeader(), mine.settings.value, Duration.ZERO)
        }.toString()
        val source = dataSource(mine, testSettingsSpec)

        source.open("content://x/a.json")
        assertTrue(source.settings.settings.value[SettingKeys.MAP_SHOW_RAW_DATA])
        source.setUseMySettings(true)
        assertTrue(source.settings.settings.value[SettingKeys.MAP_SHOW_RAW_DATA])

        source.close()
        assertFalse(source.settings.settings.value[SettingKeys.MAP_SHOW_RAW_DATA])
    }
}
