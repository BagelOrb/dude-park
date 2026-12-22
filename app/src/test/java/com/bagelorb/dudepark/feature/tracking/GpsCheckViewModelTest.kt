package com.bagelorb.dudepark.feature.tracking

import app.cash.turbine.test
import com.bagelorb.dudepark.core.location.FixResult
import com.bagelorb.dudepark.core.testing.FakeLocationSource
import com.bagelorb.dudepark.core.testing.aFix
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
class GpsCheckViewModelTest {
    private val now = Instant.parse("2026-01-01T12:00:10Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val source = FakeLocationSource()

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val settings = testSettingsRepository()

    private fun viewModel() = GpsCheckViewModel(source, clock, settings)

    @Test
    fun receivedFixIsShownWithAccuracyAndAge() = runTest {
        source.autoResponse = FixResult.Fix(aFix(latitude = 52.123456, longitude = 5.654321, accuracyMeters = 4f))
        val vm = viewModel()
        runCurrent()

        val state = vm.uiState.value
        assertEquals(GpsStatus.FixReceived, state.status)
        assertEquals(52.123456, state.fix?.latitude)
        assertEquals(5.654321, state.fix?.longitude)
        assertEquals(10L, state.fixAgeSeconds)
    }

    @Test
    fun searchingIsShownWhileWaitingForGps() = runTest {
        val vm = viewModel()
        runCurrent()

        assertEquals(GpsStatus.Searching, vm.uiState.value.status)
        assertTrue(vm.uiState.value.isSearching)
    }

    @Test
    fun lastKnownFixIsShownWhileSearching() = runTest {
        source.lastKnown = aFix(latitude = 51.0)
        val vm = viewModel()
        runCurrent()

        assertEquals(51.0, vm.uiState.value.fix?.latitude)
    }

    @Test
    fun statusGoesFromSearchingToFixReceived() = runTest {
        val vm = viewModel()
        vm.uiState.test {
            assertEquals(GpsStatus.Idle, awaitItem().status)
            assertEquals(GpsStatus.Searching, awaitItem().status)
            source.respond(FixResult.Fix(aFix()))
            assertEquals(GpsStatus.FixReceived, awaitItem().status)
        }
    }

    @Test
    fun searchEndsWhenFixArrives() = runTest {
        val vm = viewModel()
        runCurrent()
        source.respond(FixResult.Fix(aFix()))
        runCurrent()

        assertFalse(vm.uiState.value.isSearching)
        assertEquals(GpsStatus.FixReceived, vm.uiState.value.status)
    }

    @Test
    fun missingPermissionAsksForIt() = runTest {
        source.autoResponse = FixResult.PermissionMissing(approximateOnly = false)
        val vm = viewModel()
        runCurrent()

        assertEquals(GpsStatus.WaitingForPermission, vm.uiState.value.status)
        assertTrue(vm.uiState.value.permissionPromptPending)
    }

    @Test
    fun promptIsClearedOnceShown() = runTest {
        source.autoResponse = FixResult.PermissionMissing(approximateOnly = false)
        val vm = viewModel()
        runCurrent()
        vm.onPermissionPromptShown()

        assertFalse(vm.uiState.value.permissionPromptPending)
    }

    @Test
    fun deniedPermissionIsExplainedWithoutAskingAgain() = runTest {
        source.autoResponse = FixResult.PermissionMissing(approximateOnly = false)
        val vm = viewModel()
        runCurrent()
        vm.onPermissionPromptShown()
        vm.onPermissionResult()
        runCurrent()

        assertEquals(GpsStatus.PermissionDenied, vm.uiState.value.status)
        assertFalse(vm.uiState.value.permissionPromptPending)
    }

    @Test
    fun approximateOnlyPermissionIsExplained() = runTest {
        source.autoResponse = FixResult.PermissionMissing(approximateOnly = true)
        val vm = viewModel()
        runCurrent()
        vm.onPermissionPromptShown()
        vm.onPermissionResult()
        runCurrent()

        assertEquals(GpsStatus.ApproximateOnly, vm.uiState.value.status)
        assertFalse(vm.uiState.value.permissionPromptPending)
    }

    @Test
    fun grantedPermissionStartsTheSearch() = runTest {
        source.autoResponse = FixResult.PermissionMissing(approximateOnly = false)
        val vm = viewModel()
        runCurrent()
        source.autoResponse = FixResult.Fix(aFix())
        vm.onPermissionResult()
        runCurrent()

        assertEquals(GpsStatus.FixReceived, vm.uiState.value.status)
    }

    @Test
    fun refreshAfterDenialAsksAgain() = runTest {
        source.autoResponse = FixResult.PermissionMissing(approximateOnly = false)
        val vm = viewModel()
        runCurrent()
        vm.onPermissionPromptShown()
        vm.onPermissionResult()
        runCurrent()
        vm.refresh()
        runCurrent()

        assertTrue(vm.uiState.value.permissionPromptPending)
    }

    @Test
    fun switchedOffGpsIsReported() = runTest {
        source.autoResponse = FixResult.GpsOff
        val vm = viewModel()
        runCurrent()

        assertEquals(GpsStatus.GpsOff, vm.uiState.value.status)
        assertFalse(vm.uiState.value.isSearching)
    }

    @Test
    fun providerWithoutPositionIsReported() = runTest {
        source.autoResponse = FixResult.NoFix
        val vm = viewModel()
        runCurrent()

        assertEquals(GpsStatus.NoFix, vm.uiState.value.status)
    }

    @Test
    fun searchTimesOutAfterSixtySeconds() = runTest {
        val vm = viewModel()
        advanceTimeBy(59_000)
        assertEquals(GpsStatus.Searching, vm.uiState.value.status)
        advanceTimeBy(2_000)

        assertEquals(GpsStatus.TimedOut, vm.uiState.value.status)
        assertFalse(vm.uiState.value.isSearching)
    }

    @Test
    fun theSearchTimeoutIsTheSetting() = runTest {
        settings.set("tracking.gpsSearchTimeoutSeconds", 10)
        val vm = viewModel()
        advanceTimeBy(9_000)
        assertEquals(GpsStatus.Searching, vm.uiState.value.status)
        advanceTimeBy(2_000)

        assertEquals(GpsStatus.TimedOut, vm.uiState.value.status)
    }

    @Test
    fun refreshWhileSearchingDoesNotStartASecondSearch() = runTest {
        val vm = viewModel()
        runCurrent()
        vm.refresh()
        runCurrent()

        assertEquals(1, source.currentFixCalls)
    }

    @Test
    fun refreshAfterTimeoutSearchesAgain() = runTest {
        val vm = viewModel()
        advanceTimeBy(61_000)
        vm.refresh()
        runCurrent()

        assertEquals(2, source.currentFixCalls)
    }

    @Test
    fun noFixIsShownWhileSearchingWithoutALastKnownFix() = runTest {
        val vm = viewModel()
        runCurrent()

        assertTrue(vm.uiState.value.isSearching)
        assertNull(vm.uiState.value.fix)
    }
}
