package com.bagelorb.dudepark.feature.map.parkings

import com.bagelorb.dudepark.core.location.LocResult
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.testing.FakeLocationSource
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.feature.map.parkings.MyLocationAnswer.Found
import com.bagelorb.dudepark.feature.map.parkings.MyLocationAnswer.Problem
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.ViewModel::class)
class MyLocationViewModelTest {
    private val source = FakeLocationSource()
    private val recorded = MutableStateFlow<Loc?>(null)
    private val answers = mutableListOf<MyLocationAnswer>()

    private val earlier = aLoc(latitude = 52.1, time = Instant.parse("2026-01-01T12:00:00Z"))
    private val later = aLoc(latitude = 52.2, time = Instant.parse("2026-01-01T12:05:00Z"))
    private val now = aLoc(latitude = 52.3, time = Instant.parse("2026-01-01T12:10:00Z"))

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel() = MyLocationViewModel(source, recorded, testSettingsRepository()).also { vm ->
        backgroundScope.launch { vm.answers.collect { answers += it } }
        runCurrent()
    }

    private fun TestScope.locate(vm: MyLocationViewModel) {
        vm.locate()
        runCurrent()
    }

    @Test
    fun itGoesToTheLastKnownLocAtOnceAndToTheNewOneOnceItIsThere() = runTest {
        source.lastKnown = earlier
        val vm = viewModel()

        locate(vm)
        assertEquals(listOf(Found(earlier)), answers)
        assertTrue(vm.uiState.value.isSearching)

        source.respond(LocResult.Received(now))
        runCurrent()
        assertEquals(listOf(Found(earlier), Found(now)), answers)
        assertEquals(MyLocationUiState(loc = now), vm.uiState.value)
    }

    @Test
    fun aRecordedLocThatIsNewerThanTheLastKnownOneIsWhereItGoesFirst() = runTest {
        source.lastKnown = earlier
        recorded.value = later

        locate(viewModel())

        assertEquals(listOf(Found(later)), answers)
    }

    @Test
    fun pressingTwiceGoesThereTwice() = runTest {
        source.autoResponse = LocResult.Received(now)
        val vm = viewModel()

        locate(vm)
        locate(vm)

        assertEquals(listOf(Found(now), Found(now)), answers)
    }

    @Test
    fun aLocThatComesAfterTheUserTookOverIsIgnored() = runTest {
        val vm = viewModel()
        locate(vm)

        vm.stop()
        source.respond(LocResult.Received(now))
        runCurrent()

        assertEquals(emptyList<MyLocationAnswer>(), answers)
        assertFalse(vm.uiState.value.isSearching)
    }

    @Test
    fun withoutPermissionItAsksAndThenLooksAgain() = runTest {
        source.autoResponse = LocResult.PermissionMissing(approximateOnly = false)
        val vm = viewModel()
        locate(vm)
        assertTrue(vm.uiState.value.permissionPromptPending)
        assertEquals(emptyList<MyLocationAnswer>(), answers)

        vm.onPermissionPromptShown()
        source.autoResponse = LocResult.Received(now)
        vm.onPermissionResult()
        runCurrent()

        assertFalse(vm.uiState.value.permissionPromptPending)
        assertEquals(listOf(Found(now)), answers)
    }

    @Test
    fun aRefusedPermissionIsSaidAndNotAskedForAgainByItself() = runTest {
        source.autoResponse = LocResult.PermissionMissing(approximateOnly = false)
        val vm = viewModel()

        vm.onPermissionResult()
        runCurrent()
        source.autoResponse = LocResult.PermissionMissing(approximateOnly = true)
        vm.onPermissionResult()
        runCurrent()

        assertEquals(listOf(Problem.DENIED, Problem.APPROXIMATE_ONLY), answers)
        assertFalse(vm.uiState.value.permissionPromptPending)
    }

    @Test
    fun gpsThatIsOffOrFindsNothingIsSaid() = runTest {
        val vm = viewModel()

        source.autoResponse = LocResult.GpsOff
        locate(vm)
        source.autoResponse = LocResult.NoLoc
        locate(vm)

        assertEquals(listOf(Problem.GPS_OFF, Problem.NOT_FOUND), answers)
    }

    @Test
    fun itGivesUpAfterTheSearchTimeout() = runTest {
        val vm = viewModel()
        locate(vm)

        advanceTimeBy(59_000)
        assertEquals(emptyList<MyLocationAnswer>(), answers)
        advanceTimeBy(2_000)

        assertEquals(listOf(Problem.NOT_FOUND), answers)
        assertFalse(vm.uiState.value.isSearching)
    }
}
