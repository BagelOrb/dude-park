package com.bagelorb.dudepark.feature.account

import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.testing.FakeSettingsDocuments
import com.bagelorb.dudepark.core.testing.InMemorySettingsStore
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.ViewModel::class)
class SettingsViewModelTest {
    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val documents = FakeSettingsDocuments()
    private val settings = testSettingsRepository(InMemorySettingsStore(), documents)

    private fun TestScope.viewModel() = SettingsViewModel(settings, ioDispatcher = UnconfinedTestDispatcher(testScheduler))

    private fun SettingsViewModel.row(key: String) = uiState.value.sections.flatMap { it.rows }.first { it.def.key == key }

    @Test
    fun sectionsFollowTheGroupsOfTheDefaultsFile() = runTest {
        assertEquals(listOf("tracking", "map", "pins", "detection", "classification", "battery", "app"), viewModel().uiState.value.sections.map { it.group })
    }

    @Test
    fun everySettingHasARowWithItsValue() = runTest {
        val vm = viewModel()

        assertEquals(82, vm.uiState.value.sections.sumOf { it.rows.size })
        assertEquals(60, vm.row("tracking.fixIntervalSeconds").value)
        assertTrue(vm.row("tracking.fixIntervalSeconds").isDefault)
    }

    @Test
    fun aRowThatDiffersFromTheDefaultIsMarked() = runTest {
        val vm = viewModel()

        assertTrue(vm.submit("tracking.fixIntervalSeconds", "120"))

        assertEquals(120, vm.row("tracking.fixIntervalSeconds").value)
        assertFalse(vm.row("tracking.fixIntervalSeconds").isDefault)
    }

    @Test
    fun aValueOutsideTheRangeIsNotSaved() = runTest {
        val vm = viewModel()

        assertFalse(vm.submit("tracking.fixIntervalSeconds", "5"))

        assertEquals(60, settings.settings.value[SettingKeys.LOC_INTERVAL_SECONDS])
    }

    @Test
    fun aSwitchAndAnEnumChoiceAreSaved() = runTest {
        val vm = viewModel()

        vm.setValue("map.hideInaccurate", false)
        vm.setValue("map.timeRange", "all")

        assertFalse(settings.settings.value[SettingKeys.MAP_HIDE_INACCURATE])
        assertEquals("all", settings.settings.value[SettingKeys.MAP_TIME_RANGE])
    }

    @Test
    fun resetPutsOneRowBackAndResetAllEveryRow() = runTest {
        val vm = viewModel()
        vm.submit("tracking.fixIntervalSeconds", "120")
        vm.submit("detection.maxGapMinutes", "9")

        vm.reset("tracking.fixIntervalSeconds")
        assertTrue(vm.row("tracking.fixIntervalSeconds").isDefault)
        assertFalse(vm.row("detection.maxGapMinutes").isDefault)

        vm.resetAll()
        assertTrue(vm.row("detection.maxGapMinutes").isDefault)
    }

    @Test
    fun savingToAFileWritesTheUserFileAndSaysSo() = runTest {
        val vm = viewModel()
        vm.submit("detection.maxGapMinutes", "9")

        vm.saveTo("content://out")

        assertEquals("""{"version":3,"values":{"detection.maxGapMinutes":9}}""", documents.files["content://out"])
        assertEquals(SettingsMessage.Saved, vm.uiState.value.message)
    }

    @Test
    fun loadingAFileReplacesTheValuesAndSaysSo() = runTest {
        val vm = viewModel()
        documents.files["content://in"] = """{"version":3,"values":{"detection.maxGapMinutes":9}}"""

        vm.loadFrom("content://in")

        assertEquals(9, vm.row("detection.maxGapMinutes").value)
        assertEquals(SettingsMessage.Loaded, vm.uiState.value.message)
    }

    @Test
    fun loadingAnUnusableFileSaysSoAndChangesNothing() = runTest {
        val vm = viewModel()
        vm.submit("detection.maxGapMinutes", "9")
        documents.files["content://in"] = "nonsense"

        vm.loadFrom("content://in")

        assertEquals(9, vm.row("detection.maxGapMinutes").value)
        assertEquals(SettingsMessage.LoadFailed, vm.uiState.value.message)
    }

    @Test
    fun aMessageGoesAwayOnceShown() = runTest {
        val vm = viewModel()
        vm.saveTo("content://out")

        vm.onMessageShown()

        assertNull(vm.uiState.value.message)
    }

    @Test
    fun cancellingAPickerDoesNothing() = runTest {
        val vm = viewModel()

        vm.saveTo(null)
        vm.loadFrom(null)

        assertNull(vm.uiState.value.message)
    }
}
