package com.bagelorb.dudepark.feature.account

import com.bagelorb.dudepark.core.backup.RestoreResult
import com.bagelorb.dudepark.core.export.DataExporter
import com.bagelorb.dudepark.core.export.DataSource
import com.bagelorb.dudepark.core.export.DataView
import com.bagelorb.dudepark.core.export.ExportApp
import com.bagelorb.dudepark.core.export.ExportCounts
import com.bagelorb.dudepark.core.export.ExportDevice
import com.bagelorb.dudepark.core.export.ExportReader
import com.bagelorb.dudepark.core.export.OpenResult
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsMigration
import com.bagelorb.dudepark.core.settings.SettingsSnapshot
import com.bagelorb.dudepark.core.settings.SettingsSpec
import com.bagelorb.dudepark.core.settings.TimeFilter
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeDatabaseRestore
import com.bagelorb.dudepark.core.testing.FakeImportStore
import com.bagelorb.dudepark.core.testing.FakeLocationFixRepository
import com.bagelorb.dudepark.core.testing.FakeSettingsDocuments
import com.bagelorb.dudepark.core.testing.aFix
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
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class DataViewModelTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val clock = Clock.fixed(Instant.parse("2026-12-21T17:30:00Z"), ZoneId.of("Europe/Amsterdam"))
    private val fixes = FakeLocationFixRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val settings = testSettingsRepository()
    private val documents = FakeSettingsDocuments()
    private val store = FakeImportStore()
    private val restore = FakeDatabaseRestore()

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val dataSource = DataSource(
        fixes, estimates, settings, store, ExportReader(testSettingsSpec) { }, documents,
        displayName = { it.substringAfterLast('/') }, log = { }, scope = CoroutineScope(Dispatchers.Unconfined), dispatcher = Dispatchers.Unconfined,
    )

    private fun exporter() = DataExporter(
        fixes, estimates, settings, ExportApp("0.2-abc", 1, "abc", 2), ExportDevice("Pixel 9", 35), clock, folder.newFolder(), { Duration.ofMinutes(2) },
        openOutput = { uri -> File(folder.root, uri.substringAfterLast('/')).outputStream() }, log = { }, dispatcher = Dispatchers.Unconfined,
    )

    private fun viewModel(backupAvailable: Boolean = true) = DataViewModel(restore, backupAvailable, dataSource, exporter(), settings)

    /** The least a file needs to be an export of this version. */
    private val minimalExport =
        """{"format": "dudepark-export", "formatVersion": 1, "exportedAt": "2026-12-21T18:30:00+01:00", "timeZone": "UTC", "fixes": []}"""

    private val recent get() = clock.instant().minusSeconds(3600)

    // --- Export ---

    @Test
    fun theExportDialogStartsWithTheChoiceOfTheMap() = runTest {
        settings.update(mapOf(SettingKeys.MAP_TIME_RANGE to "last7d"))
        val vm = viewModel()

        vm.onExportClicked()
        runCurrent()

        assertEquals(TimeFilter.Last7Days, vm.uiState.value.exportDialog?.filter)
    }

    @Test
    fun theDialogShowsHowManyRowsTheFileWillHold() = runTest {
        fixes.save(aFix(time = recent))
        fixes.save(aFix(time = recent.plusSeconds(60)))
        estimates.save(ActivityEstimate(recent, mapOf(ActivityType.STILL to 90)))
        val vm = viewModel()

        vm.onExportClicked() // the default choice is the last 24 hours
        assertNull(vm.uiState.value.exportDialog?.counts)
        runCurrent()

        assertEquals(ExportCounts(fixes = 2, estimates = 1), vm.uiState.value.exportDialog?.counts)
    }

    @Test
    fun chosingAnotherRangeCountsAgain() = runTest {
        fixes.save(aFix(time = recent))
        fixes.save(aFix(time = recent.minus(Duration.ofDays(3))))
        val vm = viewModel()
        vm.onExportClicked()
        runCurrent()

        vm.onRangeChosen(TimeFilter.All)
        runCurrent()

        assertEquals(TimeFilter.All, vm.uiState.value.exportDialog?.filter)
        assertEquals(2, vm.uiState.value.exportDialog?.counts?.fixes)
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
        fixes.save(aFix(time = recent))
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
        fixes.save(aFix(time = recent))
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
        val result = RestoreResult.Restored(fixesAdded = 120, fixesSkipped = 10, estimatesAdded = 40, estimatesSkipped = 5)
        restore.result = result
        val vm = viewModel()
        vm.onBackupFilePicked("content://picked/1")
        runCurrent()

        assertEquals(listOf("content://picked/1"), restore.restored)
        assertEquals(result, vm.uiState.value.restoreResult)
    }

    @Test
    fun anErrorResultIsShownToo() = runTest {
        restore.result = RestoreResult.Unreadable
        val vm = viewModel()
        vm.onBackupFilePicked("content://picked/1")
        runCurrent()

        assertEquals(RestoreResult.Unreadable, vm.uiState.value.restoreResult)
    }

    @Test
    fun restoreIsInProgressUntilTheResultArrives() = runTest {
        restore.gate = CompletableDeferred()
        val vm = viewModel()
        vm.onBackupFilePicked("content://picked/1")
        runCurrent()
        assertTrue(vm.uiState.value.restoreInProgress)

        restore.gate?.complete(Unit)
        runCurrent()
        assertFalse(vm.uiState.value.restoreInProgress)
    }

    @Test
    fun cancellingTheRestorePickerRestoresNothing() = runTest {
        val vm = viewModel()
        vm.onBackupFilePicked(null)
        runCurrent()

        assertTrue(restore.restored.isEmpty())
        assertNull(vm.uiState.value.restoreResult)
    }

    // --- Settings carry over (T21) ---

    private val saved = Instant.parse("2026-12-20T08:00:00Z")
    private val backupSettings = SettingsSnapshot("""{"version":1,"values":{"detection.maxGapMinutes":9}}""", saved)

    private fun restoredWith(snapshot: SettingsSnapshot?) {
        restore.result = RestoreResult.Restored(1, 0, 0, 0, snapshot)
    }

    private fun TestScope.restoreAndSettle(vm: DataViewModel) {
        vm.onBackupFilePicked("content://picked/1")
        runCurrent()
    }

    @Test
    fun aFreshInstallAppliesTheBackupsSettingsWithoutAsking() = runTest {
        restoredWith(backupSettings)
        val vm = viewModel()

        restoreAndSettle(vm)

        assertEquals(9, settings.settings.value.int("detection.maxGapMinutes"))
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

        assertEquals(backupSettings, vm.uiState.value.settingsPrompt)
        assertNull(vm.uiState.value.settingsOutcome)
        assertEquals(120, settings.settings.value.int("tracking.fixIntervalSeconds"))
    }

    @Test
    fun keepMineChangesNothing() = runTest {
        settings.set("tracking.fixIntervalSeconds", 120)
        restoredWith(backupSettings)
        val vm = viewModel()
        restoreAndSettle(vm)

        vm.onKeepMySettings()
        runCurrent()

        assertEquals(120, settings.settings.value.int("tracking.fixIntervalSeconds"))
        assertEquals(5, settings.settings.value.int("detection.maxGapMinutes"))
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

        assertEquals(60, settings.settings.value.int("tracking.fixIntervalSeconds"))
        assertEquals(9, settings.settings.value.int("detection.maxGapMinutes"))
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
        assertEquals(120, settings.settings.value.int("tracking.fixIntervalSeconds"))
        assertTrue(vm.uiState.value.restoreResult is RestoreResult.Restored)
    }

    @Test
    fun corruptSnapshotJsonLeavesSettingsAloneAndSaysSo() = runTest {
        restoredWith(SettingsSnapshot("{not json", saved))
        val vm = viewModel()

        restoreAndSettle(vm)

        assertEquals(SettingsRestoreOutcome.Unreadable, vm.uiState.value.settingsOutcome)
        assertNull(vm.uiState.value.settingsPrompt)
        assertTrue(settings.settings.value.changed().isEmpty())
        assertTrue(vm.uiState.value.restoreResult is RestoreResult.Restored)
    }

    @Test
    fun replacingWithCorruptSnapshotJsonKeepsMySettingsAndSaysSo() = runTest {
        settings.set("tracking.fixIntervalSeconds", 120)
        restoredWith(SettingsSnapshot("{not json", saved))
        val vm = viewModel()
        restoreAndSettle(vm)

        vm.onReplaceSettings()
        runCurrent()

        assertEquals(SettingsRestoreOutcome.Unreadable, vm.uiState.value.settingsOutcome)
        assertEquals(120, settings.settings.value.int("tracking.fixIntervalSeconds"))
    }

    @Test
    fun aBackupWhoseSettingsAreOlderRunsTheMigrationChain() = runTest {
        val specV2 = SettingsSpec(testSettingsSpec.version + 1, testSettingsSpec.defs)
        val rename = SettingsMigration(from = 1) { old -> old.mapKeys { (key, _) -> if (key == "old.gap") "detection.maxGapMinutes" else key } }
        val v2 = testSettingsRepository(spec = specV2, migrations = listOf(rename))
        val vm = DataViewModel(restore, true, dataSource, exporter(), v2)
        restoredWith(SettingsSnapshot("""{"version":1,"values":{"old.gap":9}}""", saved))

        restoreAndSettle(vm)

        assertEquals(9, v2.settings.value.int("detection.maxGapMinutes"))
    }

    @Test
    fun aRestoreThatFailedTouchesNoSettings() = runTest {
        restore.result = RestoreResult.Failed
        val vm = viewModel()

        restoreAndSettle(vm)

        assertNull(vm.uiState.value.settingsOutcome)
        assertNull(vm.uiState.value.settingsPrompt)
    }
}
