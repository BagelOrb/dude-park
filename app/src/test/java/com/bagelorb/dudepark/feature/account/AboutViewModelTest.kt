package com.bagelorb.dudepark.feature.account

import com.bagelorb.dudepark.core.location.LocationAccess
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.AppVersion
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLabelRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.FakeBackupState
import com.bagelorb.dudepark.core.testing.FakeDeviceEnvironment
import com.bagelorb.dudepark.core.testing.FakeLocationFixRepository
import com.bagelorb.dudepark.core.testing.FakeLocationPrerequisites
import com.bagelorb.dudepark.core.testing.aFix
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
    private val labels = FakeLabelRepository()
    private val marks = FakeParkingMarkRepository()
    private val prerequisites = FakeLocationPrerequisites()
    private val importedFile = MutableStateFlow<String?>(null)
    private val environment = FakeDeviceEnvironment()
    private val backupState = FakeBackupState(installId = "0a1b2c3d-4e5f")
    private val settings = testSettingsRepository()
    private val version = AppVersion(name = "0.2-abc1234", code = 4242, databaseVersion = 7, commit = "abc1234")

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = AboutViewModel(fixes, estimates, labels, marks, prerequisites, version, settings, backupState, environment, importedFile)

    @Test
    fun stateCarriesTheVersion() = runTest {
        val vm = viewModel()
        runCurrent()

        assertEquals(version, vm.uiState.value.data.version)
    }

    @Test
    fun labelAndParkingMarkCountsAndLabelledTimeFollowTheirRepositories() = runTest {
        val vm = viewModel()
        runCurrent()
        assertEquals(0, vm.uiState.value.data.labelCount)

        labels.add(Label(1, 0, 1_800_000, LabelClass.VEHICLE, null, 0, 0))
        labels.add(Label(2, 3_600_000, 5_400_000, LabelClass.STILL, null, 0, 0))
        marks.add(0, 52.0, 4.0, null)
        runCurrent()

        assertEquals(2, vm.uiState.value.data.labelCount)
        assertEquals(3_600_000L, vm.uiState.value.data.labelledMillis)
        assertEquals(1, vm.uiState.value.data.parkingMarkCount)
    }

    @Test
    fun countsFollowTheLogs() = runTest {
        val vm = viewModel()
        runCurrent()
        assertEquals(0, vm.uiState.value.data.fixCount)
        assertEquals(0, vm.uiState.value.data.estimateCount)

        fixes.save(aFix(time = Instant.parse("2026-01-01T10:00:00Z")))
        fixes.save(aFix(time = Instant.parse("2026-01-01T10:01:00Z")))
        estimates.save(ActivityEstimate(Instant.parse("2026-01-01T10:00:00Z"), mapOf(ActivityType.STILL to 90)))
        runCurrent()

        assertEquals(2, vm.uiState.value.data.fixCount)
        assertEquals(1, vm.uiState.value.data.estimateCount)
    }

    @Test
    fun permissionStatesAreShown() = runTest {
        prerequisites.access = LocationAccess.ApproximateOnly
        prerequisites.notifications = false
        prerequisites.activityRecognition = true
        val vm = viewModel()
        runCurrent()

        val permissions = vm.uiState.value.data.permissions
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

        val permissions = vm.uiState.value.data.permissions
        assertEquals(LocationAccess.Precise, permissions.location)
        assertTrue(permissions.notifications)
        assertTrue(permissions.activityRecognition)
    }

    @Test
    fun importedFileIsNoneWhileMyOwnDataIsShown() = runTest {
        val vm = viewModel()
        runCurrent()

        assertNull(vm.uiState.value.data.importedFile)
    }

    @Test
    fun importedFileFollowsTheNameOfTheOpenExport() = runTest {
        val vm = viewModel()
        runCurrent()
        importedFile.value = "failure.json"
        runCurrent()

        assertEquals("failure.json", vm.uiState.value.data.importedFile)
    }

    @Test
    fun settingsVersionAndInstallIdComeFromTheirSources() = runTest {
        val vm = viewModel()
        runCurrent()

        assertEquals(testSettingsSpec.version, vm.uiState.value.data.settingsVersion)
        assertEquals("0a1b2c3d-4e5f", vm.uiState.value.data.installId)
    }

    @Test
    fun deviceAndMapValuesComeFromTheEnvironment() = runTest {
        val vm = viewModel()
        runCurrent()

        val data = vm.uiState.value.data
        assertEquals("Pixel 9", data.deviceModel)
        assertEquals("15", data.androidRelease)
        assertEquals(35, data.apiLevel)
        assertEquals("13.8.0", data.maplibreVersion)
        assertEquals("tiles.example.org", data.tilesHost)
        assertEquals("24.30.12", data.playServicesVersion)
    }

    @Test
    fun oldestFixFollowsTheLog() = runTest {
        val vm = viewModel()
        runCurrent()
        assertNull(vm.uiState.value.data.oldestFix)

        fixes.save(aFix(time = Instant.parse("2026-01-01T10:01:00Z")))
        fixes.save(aFix(time = Instant.parse("2026-01-01T10:00:00Z")))
        runCurrent()

        assertEquals(Instant.parse("2026-01-01T10:00:00Z"), vm.uiState.value.data.oldestFix)
    }

    @Test
    fun activityRecognitionIsAvailableWithPlayServicesAndPermission() = runTest {
        val vm = viewModel()
        runCurrent()

        assertEquals(ActivityRecognitionStatus.Available, vm.uiState.value.data.activityRecognition)
    }

    @Test
    fun activityRecognitionWithoutPlayServicesSaysSo() = runTest {
        environment.playServicesAvailable = false
        prerequisites.activityRecognition = false
        val vm = viewModel()
        runCurrent()

        assertEquals(ActivityRecognitionStatus.NoPlayServices, vm.uiState.value.data.activityRecognition)
    }

    @Test
    fun activityRecognitionWithoutPermissionSaysNotGranted() = runTest {
        prerequisites.activityRecognition = false
        val vm = viewModel()
        runCurrent()

        assertEquals(ActivityRecognitionStatus.NotGranted, vm.uiState.value.data.activityRecognition)
    }

    @Test
    fun backgroundLocationIsShownInThePermissions() = runTest {
        prerequisites.backgroundLocation = true
        val vm = viewModel()
        runCurrent()

        assertTrue(vm.uiState.value.data.permissions.backgroundLocation)
    }

    @Test
    fun lastBackupAndDatabaseSizeAreRereadWhenTheScreenResumes() = runTest {
        val vm = viewModel()
        runCurrent()
        assertNull(vm.uiState.value.data.lastBackupAt)
        backupState.lastBackupAt = Instant.parse("2026-01-01T12:00:00Z")
        environment.databaseSizeBytes = 8192
        vm.onResumed()
        runCurrent()

        assertEquals(Instant.parse("2026-01-01T12:00:00Z"), vm.uiState.value.data.lastBackupAt)
        assertEquals(8192L, vm.uiState.value.data.databaseSizeBytes)
    }
}
