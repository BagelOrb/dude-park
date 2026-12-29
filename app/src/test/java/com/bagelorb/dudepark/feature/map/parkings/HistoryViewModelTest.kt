package com.bagelorb.dudepark.feature.map.parkings

import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.set
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.pins.PinChanges
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.ViewModel::class)
class HistoryViewModelTest {
    private val day = ParkingDay()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = HistoryViewModel(day.finder, day.settings)

    private fun HistoryViewModel.sources() = uiState.value.parkings?.map { it.source }

    @Test
    fun guessesAreAtFirstShownAsOnHomeAndOtherwiseWhenAskedFor() = runTest {
        day.vehicles.add(Vehicle(0, Transport.VEHICLE, 0, "Red car"))
        day.addPin(1, vehicle = day.vehicles.stored.single())
        day.addPin(2, minutesAgo = 90)
        assertEquals(listOf(ParkingSource.Pin(1), ParkingSource.Pin(2)), viewModel().sources())

        day.settings.set(SettingKeys.PINS_SHOW_GUESSES, false)
        val vm = viewModel()
        assertEquals(listOf(ParkingSource.Pin(1)) to false, vm.sources() to vm.uiState.value.showsGuesses)

        vm.showGuesses(true)
        assertEquals(2, vm.sources()?.size)
    }

    @Test
    fun withoutGuessesThereIsNothingToAskFor() = runTest {
        day.vehicles.add(Vehicle(0, Transport.VEHICLE, 0, "Red car"))
        day.addPin(1, vehicle = day.vehicles.stored.single())

        assertEquals(null, viewModel().uiState.value.showsGuesses)
    }

    @Test
    fun aGuessThatATripTookIsNotHereNow() = runTest {
        day.addPin(1)
        assertEquals(setOf(ParkingSource.Pin(1)), viewModel().uiState.value.parked)

        day.pins.apply(PinChanges(mapOf(1L to day.clock.millis()), emptySet(), emptyList()))

        assertEquals(emptySet<ParkingSource>(), viewModel().uiState.value.parked)
    }
}
