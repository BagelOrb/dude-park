package com.bagelorb.dudepark.feature.tracking

import com.bagelorb.dudepark.core.backup.RestoreResult
import com.bagelorb.dudepark.core.location.LocationAccess
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.AppVersion
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeDatabaseRestore
import com.bagelorb.dudepark.core.testing.FakeLocationFixRepository
import com.bagelorb.dudepark.core.testing.FakeLocationPrerequisites
import com.bagelorb.dudepark.core.testing.FakeTrackingController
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
class TrackingViewModelTest {
    private val repository = FakeLocationFixRepository()
    private val activityRepository = FakeActivityEstimateRepository()
    private val trackingState = TrackingState()
    private val controller = FakeTrackingController()
    private val prerequisites = FakeLocationPrerequisites()
    private val restore = FakeDatabaseRestore()

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val version = AppVersion(name = "0.2-abc1234", databaseVersion = 7)

    private fun viewModel() = TrackingViewModel(repository, activityRepository, trackingState, controller, prerequisites, restore, version)

    @Test
    fun startsAsNotTrackingWithAnEmptyLog() = runTest {
        val vm = viewModel()
        runCurrent()

        val state = vm.uiState.value
        assertFalse(state.isTracking)
        assertEquals(0, state.storedFixCount)
        assertNull(state.latestFix)
        assertNull(state.problem)
    }

    @Test
    fun stateCarriesTheAppAndDatabaseVersion() = runTest {
        val vm = viewModel()
        runCurrent()

        assertEquals(version, vm.uiState.value.version)
    }

    @Test
    fun countAndLatestFixFollowTheLog() = runTest {
        val vm = viewModel()
        runCurrent()
        repository.save(aFix(latitude = 1.0, time = Instant.parse("2026-01-01T10:00:00Z")))
        repository.save(aFix(latitude = 2.0, time = Instant.parse("2026-01-01T10:01:00Z")))
        runCurrent()

        assertEquals(2, vm.uiState.value.storedFixCount)
        assertEquals(2.0, vm.uiState.value.latestFix?.latitude)
    }

    @Test
    fun trackingStatusFollowsTrackingState() = runTest {
        val vm = viewModel()
        runCurrent()
        trackingState.set(true)
        runCurrent()

        assertTrue(vm.uiState.value.isTracking)
    }

    @Test
    fun startWithEverythingGrantedStartsTracking() = runTest {
        val vm = viewModel()
        vm.onStartClicked()

        assertEquals(1, controller.startCalls)
        assertFalse(vm.uiState.value.permissionPromptPending)
    }

    @Test
    fun startWithoutLocationPermissionAsksForItInsteadOfStarting() = runTest {
        prerequisites.access = LocationAccess.None
        val vm = viewModel()
        vm.onStartClicked()
        runCurrent()

        assertEquals(0, controller.startCalls)
        assertTrue(vm.uiState.value.permissionPromptPending)
    }

    @Test
    fun startWithoutNotificationPermissionAsksForItToo() = runTest {
        prerequisites.notifications = false
        val vm = viewModel()
        vm.onStartClicked()
        runCurrent()

        assertEquals(0, controller.startCalls)
        assertTrue(vm.uiState.value.permissionPromptPending)
    }

    @Test
    fun promptIsClearedOnceShown() = runTest {
        prerequisites.access = LocationAccess.None
        val vm = viewModel()
        vm.onStartClicked()
        runCurrent()
        vm.onPermissionPromptShown()
        runCurrent()

        assertFalse(vm.uiState.value.permissionPromptPending)
    }

    @Test
    fun grantingPreciseLocationStartsTracking() = runTest {
        prerequisites.access = LocationAccess.None
        val vm = viewModel()
        vm.onStartClicked()
        prerequisites.access = LocationAccess.Precise
        vm.onPermissionResult()
        runCurrent()

        assertEquals(1, controller.startCalls)
        assertNull(vm.uiState.value.problem)
    }

    @Test
    fun deniedNotificationsDoNotPreventTracking() = runTest {
        prerequisites.notifications = false
        val vm = viewModel()
        vm.onStartClicked()
        vm.onPermissionResult()
        runCurrent()

        assertEquals(1, controller.startCalls)
    }

    @Test
    fun deniedLocationIsExplainedAndTrackingDoesNotStart() = runTest {
        prerequisites.access = LocationAccess.None
        val vm = viewModel()
        vm.onStartClicked()
        vm.onPermissionResult()
        runCurrent()

        assertEquals(0, controller.startCalls)
        assertEquals(TrackingProblem.PermissionDenied, vm.uiState.value.problem)
    }

    @Test
    fun approximateOnlyLocationIsExplainedAndTrackingDoesNotStart() = runTest {
        prerequisites.access = LocationAccess.ApproximateOnly
        val vm = viewModel()
        vm.onStartClicked()
        vm.onPermissionResult()
        runCurrent()

        assertEquals(0, controller.startCalls)
        assertEquals(TrackingProblem.ApproximateOnly, vm.uiState.value.problem)
    }

    @Test
    fun startWhileLocationIsSwitchedOffReportsItAndDoesNotStart() = runTest {
        prerequisites.locationEnabled = false
        val vm = viewModel()
        vm.onStartClicked()
        runCurrent()

        assertEquals(0, controller.startCalls)
        assertEquals(TrackingProblem.LocationOff, vm.uiState.value.problem)
    }

    @Test
    fun switchedOffLocationIsShownWhenTheScreenResumesAndClearsWhenBackOn() = runTest {
        val vm = viewModel()
        runCurrent()
        prerequisites.locationEnabled = false
        vm.onResumed()
        runCurrent()
        assertEquals(TrackingProblem.LocationOff, vm.uiState.value.problem)

        prerequisites.locationEnabled = true
        vm.onResumed()
        runCurrent()
        assertNull(vm.uiState.value.problem)
    }

    @Test
    fun permissionProblemClearsWhenTheUserGrantsInSystemSettings() = runTest {
        prerequisites.access = LocationAccess.None
        val vm = viewModel()
        vm.onStartClicked()
        vm.onPermissionResult()
        runCurrent()
        prerequisites.access = LocationAccess.Precise
        vm.onResumed()
        runCurrent()

        assertNull(vm.uiState.value.problem)
    }

    @Test
    fun aTrackingFailureIsShownInTheUiState() = runTest {
        val vm = viewModel()
        runCurrent()
        trackingState.fail(TrackingFailure.LocationUnavailable)
        runCurrent()

        assertEquals(TrackingFailure.LocationUnavailable, vm.uiState.value.failure)
        assertFalse(vm.uiState.value.isTracking)
    }

    @Test
    fun stopStopsTracking() = runTest {
        val vm = viewModel()
        vm.onStopClicked()

        assertEquals(1, controller.stopCalls)
    }

    @Test
    fun latestActivityEstimateFollowsTheLog() = runTest {
        val vm = viewModel()
        runCurrent()
        assertNull(vm.uiState.value.latestActivity)

        val newest = ActivityEstimate(Instant.parse("2026-01-01T10:01:00Z"), mapOf(ActivityType.WALKING to 80))
        activityRepository.save(ActivityEstimate(Instant.parse("2026-01-01T10:00:00Z"), mapOf(ActivityType.STILL to 90)))
        activityRepository.save(newest)
        runCurrent()

        assertEquals(newest, vm.uiState.value.latestActivity)
    }

    @Test
    fun missingActivityPermissionIsReflectedInTheState() = runTest {
        prerequisites.activityRecognition = false
        val vm = viewModel()
        runCurrent()

        assertFalse(vm.uiState.value.activityPermissionGranted)
    }

    @Test
    fun activityPermissionGrantedInSettingsShowsWhenTheScreenResumes() = runTest {
        prerequisites.activityRecognition = false
        val vm = viewModel()
        runCurrent()
        prerequisites.activityRecognition = true
        vm.onResumed()
        runCurrent()

        assertTrue(vm.uiState.value.activityPermissionGranted)
    }

    @Test
    fun startWithoutActivityPermissionAsksForItInsteadOfStarting() = runTest {
        prerequisites.activityRecognition = false
        val vm = viewModel()
        vm.onStartClicked()
        runCurrent()

        assertEquals(0, controller.startCalls)
        assertTrue(vm.uiState.value.permissionPromptPending)
    }

    @Test
    fun deniedActivityPermissionDoesNotPreventTracking() = runTest {
        prerequisites.activityRecognition = false
        val vm = viewModel()
        vm.onStartClicked()
        vm.onPermissionResult()
        runCurrent()

        assertEquals(1, controller.startCalls)
        assertFalse(vm.uiState.value.activityPermissionGranted)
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
