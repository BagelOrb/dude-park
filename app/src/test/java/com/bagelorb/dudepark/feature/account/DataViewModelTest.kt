package com.bagelorb.dudepark.feature.account

import com.bagelorb.dudepark.core.backup.DatabaseRestore
import com.bagelorb.dudepark.core.backup.RestoreResult
import com.bagelorb.dudepark.core.data.OwnData
import com.bagelorb.dudepark.core.datasource.DataSource
import com.bagelorb.dudepark.core.datasource.DataView
import com.bagelorb.dudepark.core.datasource.OpenResult
import com.bagelorb.dudepark.core.export.DataExporter
import com.bagelorb.dudepark.core.export.ExportApp
import com.bagelorb.dudepark.core.export.ExportCounts
import com.bagelorb.dudepark.core.export.ExportDevice
import com.bagelorb.dudepark.core.export.ExportReader
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsMigration
import com.bagelorb.dudepark.core.settings.SettingsSnapshot
import com.bagelorb.dudepark.core.settings.SettingsSpec
import com.bagelorb.dudepark.core.settings.set
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeClassCorrectionRepository
import com.bagelorb.dudepark.core.testing.FakeDatabaseRestore
import com.bagelorb.dudepark.core.testing.FakeImportStore
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.FakeSettingsDocuments
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.ViewModel::class)
class DataViewModelTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val clock = Clock.fixed(Instant.parse("2026-12-21T17:30:00Z"), ZoneId.of("Europe/Amsterdam"))
    private val locs = FakeLocRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val settings = testSettingsRepository()
    private val documents = FakeSettingsDocuments()
    private val logged = mutableListOf<String>()
    private val store = FakeImportStore()
    private val restore = FakeDatabaseRestore()

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val dataSource = DataSource(
        OwnData(locs, estimates, FakeParkingMarkRepository(), settings, FakeClassCorrectionRepository()), store, ExportReader(testSettingsSpec) { }, documents,
        displayName = { it.substringAfterLast('/') }, log = { }, scope = CoroutineScope(Dispatchers.Unconfined), dispatcher = Dispatchers.Unconfined,
    )

    private fun exporter(cacheDir: File = folder.newFolder()) = DataExporter(
        OwnData(locs, estimates, FakeParkingMarkRepository(), settings, FakeClassCorrectionRepository()), ExportApp("0.2-abc", 1, "abc", 2), ExportDevice("Pixel 9", 35), clock, cacheDir, { Duration.ofMinutes(2) },
        openOutput = { uri -> File(folder.root, uri.substringAfterLast('/')).outputStream() }, log = { }, dispatcher = Dispatchers.Unconfined,
    )

    private fun viewModel(backupAvailable: Boolean = true) = DataViewModel(restore, backupAvailable, dataSource, exporter(), settings) { message, _ -> logged += message }

    /** The least a file needs to be an export of this version. */
    private val minimalExport =
        """{"format": "dudepark-export", "formatVersion": 1, "exportedAt": "2026-12-21T18:30:00+01:00", "timeZone": "UTC", "fixes": []}"""

    private val recent get() = clock.instant().minusSeconds(3600)

    // --- Export ---

    @Test
    fun theExportDialogStartsWithTheChoiceOfTheMap() = runTest {
        settings.update(mapOf(SettingKeys.MAP_TIME_RANGE.name to "last7d"))
        val vm = viewModel()

        vm.onExportClicked()
        runCurrent()

        assertEquals(TimeFilter.Last7Days, vm.uiState.value.exportDialog?.filter)
    }

    @Test
    fun aShareThatCannotBeWrittenSaysSoAndIsLogged() = runTest {
        // A file where the cache directory should be: nothing can be written in it.
        val vm = DataViewModel(restore, true, dataSource, exporter(folder.newFile()), settings) { message, _ -> logged += message }
        vm.onExportClicked()

        vm.onShareClicked()
        runCurrent()

        assertEquals(ExportMessage.Failed, vm.uiState.value.exportMessage)
        assertEquals(listOf("Writing the export to share failed"), logged)
    }

    @Test
    fun theDialogShowsHowManyRowsTheFileWillHold() = runTest {
        locs.save(aLoc(time = recent))
        locs.save(aLoc(time = recent.plusSeconds(60)))
        estimates.save(ActivityEstimate(recent, mapOf(ActivityType.STILL to 90)))
        val vm = viewModel()

        vm.onExportClicked() // the default choice is the last 24 hours
        assertNull(vm.uiState.value.exportDialog?.counts)
        runCurrent()

        assertEquals(ExportCounts(locs = 2, estimates = 1), vm.uiState.value.exportDialog?.counts)
    }

    @Test
    fun chosingAnotherRangeCountsAgain() = runTest {
        locs.save(aLoc(time = recent))
        locs.save(aLoc(time = recent.minus(Duration.ofDays(3))))
        val vm = viewModel()
        vm.onExportClicked()
        runCurrent()

        vm.onRangeChosen(TimeFilter.All)
        runCurrent()

        assertEquals(TimeFilter.All, vm.uiState.value.exportDialog?.filter)
        assertEquals(2, vm.uiState.value.exportDialog?.counts?.locs)
    }

    @Test
    fun dismissingTheDialogClosesItWithoutWritingAnything() = runTest {
        val vm = viewModel()
        vm.onExportClicked()
        runCurrent()

        vm.onExportDismissed()
        runCurrent()

        assertNull(vm.uiState.value.exportDialog)
        assertNull(vm.uiState.value.pendingShare)
    }

    @Test
    fun shareWritesTheFileAndHandsItToTheScreen() = runTest {
        locs.save(aLoc(time = recent))
        val vm = viewModel()
        vm.onExportClicked()
        runCurrent()

        vm.onShareClicked()
        runCurrent()

        val file = checkNotNull(vm.uiState.value.pendingShare)
        assertEquals("dudepark-export-2026-12-20_2026-12-21.json", file.name)
        assertTrue(file.readText().contains("\"format\": \"dudepark-export\""))
        assertNull(vm.uiState.value.exportDialog)

        vm.onShareHandled()
        runCurrent()
        assertNull(vm.uiState.value.pendingShare)
    }

    @Test
    fun saveAsksTheScreenForADocumentNamedAfterTheExport() = runTest {
        val vm = viewModel()
        vm.onExportClicked()
        runCurrent()

        vm.onSaveClicked()
        runCurrent()

        assertEquals("dudepark-export-2026-12-20_2026-12-21.json", vm.uiState.value.pendingSave)
        vm.onSavePickerLaunched()
        runCurrent()
        assertNull(vm.uiState.value.pendingSave)
    }

    @Test
    fun theChosenDocumentReceivesTheExportAndTheDialogCloses() = runTest {
        locs.save(aLoc(time = recent))
        val vm = viewModel()
        vm.onExportClicked()
        runCurrent()
        vm.onSaveClicked()

        vm.onSaveTargetPicked("content://docs/saved.json")
        runCurrent()

        assertEquals(ExportMessage.Saved, vm.uiState.value.exportMessage)
        assertNull(vm.uiState.value.exportDialog)
        assertTrue(File(folder.root, "saved.json").readText().contains("\"fixes\": ["))
    }

    @Test
    fun cancellingTheSavePickerKeepsTheDialogOpen() = runTest {
        val vm = viewModel()
        vm.onExportClicked()
        runCurrent()
        vm.onSaveClicked()

        vm.onSaveTargetPicked(null)
        runCurrent()

        assertNotNull(vm.uiState.value.exportDialog)
        assertNull(vm.uiState.value.exportMessage)
    }

    // --- Open export ---

    @Test
    fun aPickedExportIsOpenedAndTheViewShowsItsName() = runTest {
        documents.files["content://x/failure.json"] = minimalExport
        val vm = viewModel()
        runCurrent()

        vm.onOpenExportPicked("content://x/failure.json")
        runCurrent()

        assertEquals("failure.json", vm.uiState.value.viewing)
        assertNull(vm.uiState.value.openFailure)
    }

    @Test
    fun aFileThatIsNotAnExportShowsTheReasonAndChangesNothing() = runTest {
        documents.files["content://x/other.json"] = """{"hello": "world"}"""
        val vm = viewModel()

        vm.onOpenExportPicked("content://x/other.json")
        runCurrent()

        assertEquals(OpenResult.NotAnExport, vm.uiState.value.openFailure)
        assertNull(vm.uiState.value.viewing)
        assertEquals(DataView.Own, dataSource.view.value)
    }

    @Test
    fun cancellingTheOpenPickerDoesNothing() = runTest {
        val vm = viewModel()

        vm.onOpenExportPicked(null)
        runCurrent()

        assertNull(vm.uiState.value.openFailure)
        assertFalse(vm.uiState.value.opening)
    }

    @Test
    fun closingTheExportGoesBackToMyData() = runTest {
        documents.files["content://x/a.json"] = minimalExport
        val vm = viewModel()
        vm.onOpenExportPicked("content://x/a.json")
        runCurrent()
        assertEquals("a.json", vm.uiState.value.viewing)

        vm.onCloseExportClicked()
        runCurrent()

        assertNull(vm.uiState.value.viewing)
    }

    // --- Restore (moved here from About) ---

    @Test
    fun stateSaysWhetherThereIsABackupCopyOnThisAndroidVersion() = runTest {
        assertTrue(viewModel(backupAvailable = true).also { runCurrent() }.uiState.value.backupAvailable)
        assertFalse(viewModel(backupAvailable = false).also { runCurrent() }.uiState.value.backupAvailable)
    }

    @Test
    fun noRestoreResultIsShownBeforeAnyRestore() = runTest {
        val vm = viewModel()
        runCurrent()

        assertNull(vm.uiState.value.restoreResult)
        assertFalse(vm.uiState.value.restoreInProgress)
    }

    @Test
    fun aPickedBackupFileIsRestoredAndTheResultShown() = runTest {
        val result = RestoreResult.Restored(locsAdded = 120, locsSkipped = 10, estimatesAdded = 40, estimatesSkipped = 5)
        restore.result = result
        val vm = viewModel()
        vm.onBackupFilesPicked(listOf("content://picked/1"))
        runCurrent()

        assertEquals(listOf("content://picked/1"), restore.restored)
        assertEquals(result, vm.uiState.value.restoreResult)
    }

    @Test
    fun anErrorResultIsShownToo() = runTest {
        restore.result = RestoreResult.Unreadable
        val vm = viewModel()
        vm.onBackupFilesPicked(listOf("content://picked/1"))
        runCurrent()

        assertEquals(RestoreResult.Unreadable, vm.uiState.value.restoreFailure)
    }

    @Test
    fun restoreIsInProgressUntilTheResultArrives() = runTest {
        restore.gate = CompletableDeferred()
        val vm = viewModel()
        vm.onBackupFilesPicked(listOf("content://picked/1"))
        runCurrent()
        assertTrue(vm.uiState.value.restoreInProgress)

        restore.gate?.complete(Unit)
        runCurrent()
        assertFalse(vm.uiState.value.restoreInProgress)
    }

    @Test
    fun cancellingTheRestorePickerRestoresNothing() = runTest {
        val vm = viewModel()
        vm.onBackupFilesPicked(emptyList())
        runCurrent()

        assertTrue(restore.restored.isEmpty())
        assertNull(vm.uiState.value.restoreResult)
    }

    // --- Settings carry over ---

    private val saved = Instant.parse("2026-12-20T08:00:00Z")
    private val backupSettings = SettingsSnapshot("""{"version":3,"values":{"detection.maxGapMinutes":9}}""", saved)

    private fun restoredWith(snapshot: SettingsSnapshot?) {
        restore.result = RestoreResult.Restored(1, 0, 0, 0, snapshot)
    }

    private fun TestScope.restoreAndSettle(vm: DataViewModel) {
        vm.onBackupFilesPicked(listOf("content://picked/1"))
        runCurrent()
    }

    @Test
    fun aFreshInstallAppliesTheBackupsSettingsWithoutAsking() = runTest {
        restoredWith(backupSettings)
        val vm = viewModel()

        restoreAndSettle(vm)

        assertEquals(9, settings.settings.value[SettingKeys.MAX_GAP_MINUTES])
        assertEquals(SettingsRestoreOutcome.Applied, vm.uiState.value.settingsOutcome)
        assertNull(vm.uiState.value.settingsPrompt)
    }

    @Test
    fun mapOverridesAloneStillCountAsAFreshInstall() = runTest {
        settings.set(SettingKeys.MAP_TIME_RANGE, "last7d")
        restoredWith(backupSettings)
        val vm = viewModel()

        restoreAndSettle(vm)

        assertEquals(SettingsRestoreOutcome.Applied, vm.uiState.value.settingsOutcome)
        assertNull(vm.uiState.value.settingsPrompt)
    }

    @Test
    fun changedSettingsAskBeforeAnythingIsReplaced() = runTest {
        settings.set("tracking.fixIntervalSeconds", 120)
        restoredWith(backupSettings)
        val vm = viewModel()

        restoreAndSettle(vm)

        assertEquals(saved, vm.uiState.value.settingsPrompt?.savedAt)
        assertNull(vm.uiState.value.settingsOutcome)
        assertEquals(120, settings.settings.value[SettingKeys.LOC_INTERVAL_SECONDS])
    }

    @Test
    fun keepMineChangesNothing() = runTest {
        settings.set("tracking.fixIntervalSeconds", 120)
        restoredWith(backupSettings)
        val vm = viewModel()
        restoreAndSettle(vm)

        vm.onKeepMySettings()
        runCurrent()

        assertEquals(120, settings.settings.value[SettingKeys.LOC_INTERVAL_SECONDS])
        assertEquals(5, settings.settings.value[SettingKeys.MAX_GAP_MINUTES])
        assertEquals(SettingsRestoreOutcome.Kept, vm.uiState.value.settingsOutcome)
        assertNull(vm.uiState.value.settingsPrompt)
    }

    @Test
    fun replaceAppliesTheBackupsSettings() = runTest {
        settings.set("tracking.fixIntervalSeconds", 120)
        restoredWith(backupSettings)
        val vm = viewModel()
        restoreAndSettle(vm)

        vm.onReplaceSettings()
        runCurrent()

        assertEquals(60, settings.settings.value[SettingKeys.LOC_INTERVAL_SECONDS])
        assertEquals(9, settings.settings.value[SettingKeys.MAX_GAP_MINUTES])
        assertEquals(SettingsRestoreOutcome.Applied, vm.uiState.value.settingsOutcome)
        assertNull(vm.uiState.value.settingsPrompt)
    }

    @Test
    fun aBackupFromBeforeT21RestoresDataLeavesSettingsAndSaysSo() = runTest {
        settings.set("tracking.fixIntervalSeconds", 120)
        restoredWith(null)
        val vm = viewModel()

        restoreAndSettle(vm)

        assertEquals(SettingsRestoreOutcome.NoneInBackup, vm.uiState.value.settingsOutcome)
        assertNull(vm.uiState.value.settingsPrompt)
        assertEquals(120, settings.settings.value[SettingKeys.LOC_INTERVAL_SECONDS])
        assertTrue(vm.uiState.value.restoreResult is RestoreResult.Restored)
    }

    @Test
    fun corruptSnapshotJsonLeavesSettingsAloneAndSaysSoWithoutAsking() = runTest {
        settings.set("tracking.fixIntervalSeconds", 120)
        restoredWith(SettingsSnapshot("{not json", saved))
        val vm = viewModel()

        restoreAndSettle(vm)

        assertEquals(SettingsRestoreOutcome.Unreadable, vm.uiState.value.settingsOutcome)
        assertNull(vm.uiState.value.settingsPrompt)
        assertEquals(120, settings.settings.value[SettingKeys.LOC_INTERVAL_SECONDS])
        assertTrue(vm.uiState.value.restoreResult is RestoreResult.Restored)
    }

    @Test
    fun aBackupWhoseSettingsAreOlderRunsTheMigrationChain() = runTest {
        val nextSpec = SettingsSpec(testSettingsSpec.version + 1, testSettingsSpec.defs)
        val rename = SettingsMigration(from = testSettingsSpec.version) { old -> old.mapKeys { (key, _) -> if (key == "old.gap") "detection.maxGapMinutes" else key } }
        val settings = testSettingsRepository(spec = nextSpec, migrations = listOf(rename))
        val vm = DataViewModel(restore, true, dataSource, exporter(), settings) { _, _ -> }
        restoredWith(SettingsSnapshot("""{"version":3,"values":{"old.gap":9}}""", saved))

        restoreAndSettle(vm)

        assertEquals(9, settings.settings.value[SettingKeys.MAX_GAP_MINUTES])
    }

    @Test
    fun aRestoreThatFailedTouchesNoSettings() = runTest {
        restore.result = RestoreResult.Failed
        val vm = viewModel()

        restoreAndSettle(vm)

        assertNull(vm.uiState.value.settingsOutcome)
        assertNull(vm.uiState.value.settingsPrompt)
    }

    /** A restore that answers by URI. */
    private fun viewModelWith(answers: Map<String, RestoreResult>) = DataViewModel(
        object : DatabaseRestore {
            override suspend fun restore(uri: String) = answers.getValue(uri)
        },
        true, dataSource, exporter(), settings,
    ) { _, _ -> }

    private fun holding(gap: Int, savedAt: Instant) =
        RestoreResult.Restored(1, 0, 0, 0, SettingsSnapshot("""{"version":3,"values":{"detection.maxGapMinutes":$gap}}""", savedAt), pinsAdded = 2)

    @Test
    fun severalFilesAreRestoredAsOneWithTheSettingsSavedLast() = runTest {
        val vm = viewModelWith(mapOf("small" to holding(8, saved.plusSeconds(60)).copy(holdsLog = false), "full" to holding(9, saved)))

        vm.onBackupFilesPicked(listOf("small", "full"))
        runCurrent()

        val result = checkNotNull(vm.uiState.value.restoreResult)
        assertEquals(listOf(2, 4), listOf(result.locsAdded, result.pinsAdded))
        assertTrue(result.holdsLog)
        assertNull(vm.uiState.value.settingsPrompt)
        assertEquals(8, settings.settings.value[SettingKeys.MAX_GAP_MINUTES])
    }

    @Test
    fun oneAfterTheOtherTheSettingsSavedLastWinWithoutAsking() = runTest {
        val vm = viewModelWith(mapOf("old" to holding(9, saved), "new" to holding(8, saved.plusSeconds(60))))

        listOf("old", "new", "old").forEach {
            vm.onBackupFilesPicked(listOf(it))
            runCurrent()
            assertNull(it, vm.uiState.value.settingsPrompt)
        }

        assertEquals(8, settings.settings.value[SettingKeys.MAX_GAP_MINUTES])
    }

    @Test
    fun aFileThatCannotBeReadIsToldBesideWhatWasRestored() = runTest {
        val vm = viewModelWith(mapOf("small" to RestoreResult.Unreadable, "full" to holding(9, saved)))

        vm.onBackupFilesPicked(listOf("small", "full"))
        runCurrent()

        assertEquals(RestoreResult.Unreadable, vm.uiState.value.restoreFailure)
        assertEquals(2, vm.uiState.value.restoreResult?.pinsAdded)
    }
}
