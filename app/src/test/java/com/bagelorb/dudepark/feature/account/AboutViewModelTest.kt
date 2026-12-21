package com.bagelorb.dudepark.feature.account

import com.bagelorb.dudepark.core.backup.RestoreResult
import com.bagelorb.dudepark.core.location.LocationAccess
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.AppVersion
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeDatabaseRestore
import com.bagelorb.dudepark.core.testing.FakeLocationFixRepository
import com.bagelorb.dudepark.core.testing.FakeLocationPrerequisites
import com.bagelorb.dudepark.core.testing.aFix
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AboutViewModelTest {
    private val fixes = FakeLocationFixRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val prerequisites = FakeLocationPrerequisites()
    private val restore = FakeDatabaseRestore()
    private val version = AppVersion(name = "0.2-abc1234", databaseVersion = 7, commit = "abc1234")

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(backupAvailable: Boolean = true) =
        AboutViewModel(fixes, estimates, prerequisites, restore, version, backupAvailable)

    @Test
    fun stateCarriesTheVersion() = runTest {
        val vm = viewModel()
        runCurrent()

        assertEquals(version, vm.uiState.value.version)
    }

    @Test
    fun countsFollowTheLogs() = runTest {
        val vm = viewModel()
        runCurrent()
        assertEquals(0, vm.uiState.value.fixCount)
        assertEquals(0, vm.uiState.value.estimateCount)

        fixes.save(aFix(time = Instant.parse("2026-01-01T10:00:00Z")))
        fixes.save(aFix(time = Instant.parse("2026-01-01T10:01:00Z")))
        estimates.save(ActivityEstimate(Instant.parse("2026-01-01T10:00:00Z"), mapOf(ActivityType.STILL to 90)))
        runCurrent()

        assertEquals(2, vm.uiState.value.fixCount)
        assertEquals(1, vm.uiState.value.estimateCount)
    }

    @Test
    fun permissionStatesAreShown() = runTest {
        prerequisites.access = LocationAccess.ApproximateOnly
        prerequisites.notifications = false
        prerequisites.activityRecognition = true
        val vm = viewModel()
        runCurrent()

        val permissions = vm.uiState.value.permissions
        assertEquals(LocationAccess.ApproximateOnly, permissions.location)
        assertFalse(permissions.notifications)
        assertTrue(permissions.activityRecognition)
    }

    @Test
    fun permissionsGrantedInSystemSettingsShowWhenTheScreenResumes() = runTest {
        prerequisites.access = LocationAccess.None
        prerequisites.notifications = false
        prerequisites.activityRecognition = false
        val vm = viewModel()
        runCurrent()
        prerequisites.access = LocationAccess.Precise
        prerequisites.notifications = true
        prerequisites.activityRecognition = true
        vm.onResumed()
        runCurrent()

        val permissions = vm.uiState.value.permissions
        assertEquals(LocationAccess.Precise, permissions.location)
        assertTrue(permissions.notifications)
        assertTrue(permissions.activityRecognition)
    }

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
    fun cancellingThePickerRestoresNothing() = runTest {
        val vm = viewModel()
        vm.onBackupFilePicked(null)
        runCurrent()

        assertTrue(restore.restored.isEmpty())
        assertNull(vm.uiState.value.restoreResult)
    }
}
