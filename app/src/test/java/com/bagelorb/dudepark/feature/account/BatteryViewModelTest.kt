package com.bagelorb.dudepark.feature.account

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeDeviceEnvironment
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.ViewModel::class)
class BatteryViewModelTest {
    private val locs = FakeLocRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val environment = FakeDeviceEnvironment(batteryCapacityMah = 5000)
    private val clock = TestClock()
    private val settings = testSettingsRepository().also {
        it.set("battery.mahPerLoc", 0.5)
        it.set("battery.mahPerEstimate", 0.25)
        it.set("battery.capacityMah", 2000)
    }

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun hoursAgo(hours: Long) = clock.instant() - Duration.ofHours(hours)

    @Test
    fun theUseIsWhatThePolledLocsAndEstimatesOfTheLastDayCostOfThisBattery() = runTest {
        repeat(100) { locs.save(aLoc(time = hoursAgo(1))) }
        locs.save(aLoc(time = hoursAgo(1)).copy(provider = Loc.REPEATED)) // no GPS
        locs.save(aLoc(time = hoursAgo(25)))
        repeat(20) { estimates.save(ActivityEstimate(hoursAgo(2), mapOf(ActivityType.STILL to 100))) }
        val viewModel = BatteryViewModel(locs, estimates, environment, settings, clock)
        viewModel.onResumed()
        runCurrent()

        val state = viewModel.uiState.value!!
        assertEquals(100 to 20, state.polledLocs to state.estimates)
        assertEquals(1.0, state.use.gpsPercent, 1e-9) // 50 of 5000 mAh
        assertEquals(0.1, state.use.estimatesPercent, 1e-9)
        assertEquals(1.1, state.use.totalPercent, 1e-9)
    }

    @Test
    fun aPhoneThatDoesNotTellItsCapacityHasThatOfTheSetting() = runTest {
        environment.batteryCapacityMah = null
        locs.save(aLoc(time = hoursAgo(1)))
        val viewModel = BatteryViewModel(locs, estimates, environment, settings, clock)
        viewModel.onResumed()
        runCurrent()

        assertEquals(2000, viewModel.uiState.value!!.use.capacityMah)
    }
}
