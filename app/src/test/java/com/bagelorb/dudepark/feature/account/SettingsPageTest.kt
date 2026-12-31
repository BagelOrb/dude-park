package com.bagelorb.dudepark.feature.account

import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.Logic::class)
class SettingsPageTest {
    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun keysOn(page: SettingsPage) =
        SettingsViewModel(testSettingsRepository(), page).uiState.value.sections.flatMap { it.rows }.map { it.def.key }

    @Test
    fun theFivePagesTogetherShowEverySettingOnce() {
        val shown = SettingsPage.entries.flatMap(::keysOn)

        assertEquals(testSettingsSpec.defs.map { it.key }.sorted(), shown.sorted())
    }

    @Test
    fun theBackupHasItsOwnPageAndDeveloperModeIsAdvanced() {
        val ofBackup = setOf("fullBackupHours", "backupRetryMinutes", "backupAfterEditSeconds", "backupDays", "backupMuchLessPercent").map { "tracking.$it" }
        assertEquals(ofBackup.toSet(), keysOn(SettingsPage.BACKUP).toSet())
        assertEquals(listOf("app.developerMode"), keysOn(SettingsPage.ADVANCED).filter { it.startsWith("app.") })
        assertEquals(emptyList<String>(), keysOn(SettingsPage.PARKING).filterNot { it.startsWith("pins.") })
    }
}
