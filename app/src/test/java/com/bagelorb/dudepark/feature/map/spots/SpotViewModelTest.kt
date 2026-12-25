package com.bagelorb.dudepark.feature.map.spots

import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.set
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.spots.SpotSource
import com.bagelorb.dudepark.domain.spots.StoryStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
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

@OptIn(ExperimentalCoroutinesApi::class)
class SpotViewModelTest {
    private val day = SpotDay()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.watched(source: SpotSource) = SpotViewModel(source, day.finder, day.actions, day.locs.observeLatest(), day.settings)
        .also { backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { it.uiState.collect {} } }

    @Test
    fun aPinIsToldWithItsStoryAndCanBeRemovedAndPutBack() = runTest {
        day.record()
        day.addPin()
        val vm = watched(SpotSource.Pin(1))
        assertTrue(vm.uiState.value.story!!.any { it is StoryStep.Activity })
        assertTrue(vm.uiState.value.canRemove)

        vm.remove()
        assertNull(vm.uiState.value.spot)

        vm.undoRemoval()
        assertEquals(SpotSource.Pin(1), vm.uiState.value.spot?.source)
        assertNull(vm.uiState.value.removal)
    }

    @Test
    fun aPossibleSpotCannotBeRemovedAndRawDataNeedDeveloperMode() = runTest {
        val vm = watched(SpotSource.RideEnd(Transport.VEHICLE, 1000, Place(52.0, 5.0)))
        assertFalse(vm.uiState.value.canRemove)
        assertFalse(vm.uiState.value.developerMode)

        day.settings.set(SettingKeys.DEVELOPER_MODE, true)

        assertTrue(vm.uiState.value.developerMode)
    }
}
