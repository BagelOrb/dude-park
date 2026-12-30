package com.bagelorb.dudepark.feature.tracking

import com.bagelorb.dudepark.core.location.LocationAccess
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeLocationPrerequisites
import com.bagelorb.dudepark.core.testing.FakeTrackingController
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import java.time.Instant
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
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.ViewModel::class)
class TrackingViewModelTest {
    private val repository = FakeLocRepository()
    private val activityRepository = FakeActivityEstimateRepository()
    private val trackingState = TrackingState()
    private val controller = FakeTrackingController()
    private val prerequisites = FakeLocationPrerequisites()

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = TrackingViewModel(repository, activityRepository, trackingState, controller, prerequisites)

    @Test
    fun startsAsNotTrackingWithAnEmptyLog() = runTest {
        val vm = viewModel()
        runCurrent()

        val state = vm.uiState.value
        assertFalse(state.isTracking)
        assertEquals(0, state.storedLocCount)
        assertNull(state.latestLoc)
        assertNull(state.problem)
    }

    @Test
    fun countAndLatestLocFollowTheLog() = runTest {
        val vm = viewModel()
        runCurrent()
        repository.save(aLoc(latitude = 1.0, time = Instant.parse("2026-01-01T10:00:00Z")))
        repository.save(aLoc(latitude = 2.0, time = Instant.parse("2026-01-01T10:01:00Z")))
        runCurrent()

        assertEquals(2, vm.uiState.value.storedLocCount)
        assertEquals(2.0, vm.uiState.value.latestLoc?.latitude)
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
    fun aBlindRecordingShowsWhyUntilItRecordsAgain() = runTest {
        val vm = viewModel()
        trackingState.set(true)
        trackingState.setBlindness(Blindness.NoLocs)
        runCurrent()
        assertEquals(Blindness.NoLocs, vm.uiState.value.blindness)

        trackingState.setBlindness(null)
        runCurrent()
        assertNull(vm.uiState.value.blindness)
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

    // Pulling down the quick settings doesn't pause the app, so the screen doesn't resume after it.
    @Test
    fun locationSwitchedInTheQuickSettingsIsNoticedWhileTheScreenIsOpen() = runTest {
        for (tracking in listOf(true, false)) {
            trackingState.set(tracking)
            prerequisites.locationEnabled = false
            val vm = viewModel()
            vm.onResumed()
            runCurrent()
            assertEquals(TrackingProblem.LocationOff, vm.uiState.value.problem)

            prerequisites.locationEnabled = true
            runCurrent()

            assertNull("tracking: $tracking", vm.uiState.value.problem)
        }
    }

    @Test
    fun aRecordingWithoutBackgroundAccessIsNotToldTwiceToAllowIt() = runTest {
        prerequisites.notifications = false
        trackingState.set(true)
        trackingState.setBlindness(Blindness.NoBackgroundAccess)
        val vm = viewModel()
        runCurrent()

        assertEquals(listOf(TrackingHint.NotificationHidden), vm.uiState.value.hints)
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
    fun startClearsTheMessageOfAnEarlierFailure() = runTest {
        val vm = viewModel()
        trackingState.fail(TrackingFailure.LocationUnavailable)
        runCurrent()
        vm.onStartClicked()
        runCurrent()

        assertNull(vm.uiState.value.failure)
    }

    @Test
    fun noOldMessageStaysWhileThePermissionPromptIsUp() = runTest {
        prerequisites.access = LocationAccess.None
        val vm = viewModel()
        trackingState.fail(TrackingFailure.PermissionRevoked)
        vm.onPermissionResult() // denied before
        vm.onStartClicked()
        runCurrent()

        val state = vm.uiState.value
        assertTrue(state.permissionPromptPending)
        assertEquals(listOf(null, null), listOf(state.failure, state.problem))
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
    fun missingBackgroundLocationIsHintedButDoesNotPreventTracking() = runTest {
        prerequisites.backgroundLocation = false
        val vm = viewModel()
        vm.onStartClicked()
        runCurrent()

        assertEquals(1, controller.startCalls)
        assertFalse(vm.uiState.value.permissionPromptPending)
        assertEquals(listOf(TrackingHint.MayNotResume), vm.uiState.value.hints)
    }

    @Test
    fun hiddenNotificationIsHinted() = runTest {
        prerequisites.backgroundLocation = true
        prerequisites.notifications = false
        val vm = viewModel()
        runCurrent()

        assertEquals(listOf(TrackingHint.NotificationHidden), vm.uiState.value.hints)
    }

    @Test
    fun aRestrictionInTheBackgroundIsHintedUntilItIsLifted() = runTest {
        prerequisites.backgroundLocation = true
        prerequisites.restricted = true
        val vm = viewModel()
        runCurrent()
        assertEquals(listOf(TrackingHint.BackgroundRestricted), vm.uiState.value.hints)

        prerequisites.restricted = false
        vm.onResumed()
        runCurrent()
        assertEquals(emptyList<TrackingHint>(), vm.uiState.value.hints)
    }

    @Test
    fun beforeLocationIsAllowedThereAreNoHintsAsStartAsksFirst() = runTest {
        prerequisites.access = LocationAccess.None
        prerequisites.backgroundLocation = false
        prerequisites.notifications = false
        val vm = viewModel()
        runCurrent()

        assertEquals(emptyList<TrackingHint>(), vm.uiState.value.hints)
    }

    @Test
    fun hintsAppearOnceTheUserAnsweredThePrompt() = runTest {
        prerequisites.access = LocationAccess.None
        prerequisites.backgroundLocation = false
        val vm = viewModel()
        vm.onStartClicked()
        prerequisites.access = LocationAccess.Precise
        vm.onPermissionResult()
        runCurrent()

        assertEquals(listOf(TrackingHint.MayNotResume), vm.uiState.value.hints)
    }

    @Test
    fun hintsClearWhenTheUserAllowsBothInSystemSettings() = runTest {
        prerequisites.backgroundLocation = false
        prerequisites.notifications = false
        val vm = viewModel()
        runCurrent()
        prerequisites.backgroundLocation = true
        prerequisites.notifications = true
        vm.onResumed()
        runCurrent()

        assertEquals(emptyList<TrackingHint>(), vm.uiState.value.hints)
    }
}
