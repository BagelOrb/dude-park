package com.bagelorb.dudepark.feature.map.parkings

import com.bagelorb.dudepark.core.location.PlaceAnswer
import com.bagelorb.dudepark.core.testing.FakePlaceFinder
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.domain.pins.Place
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
@Category(TestKind.ViewModel::class)
class PlaceSearchViewModelTest {
    private val finder = FakePlaceFinder()
    private val dam = PlaceAnswer.Found(Place(52.373, 4.893), isExact = true)
    private val vm by lazy { PlaceSearchViewModel(finder, testSettingsRepository()) }
    private val state get() = vm.uiState.value

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun whatIsFoundIsAnsweredOnceAndTheTextStays() {
        vm.edit(" Dam 1, Amsterdam ")
        vm.search()
        assertEquals(listOf("Dam 1, Amsterdam"), finder.asked)
        assertEquals(PlaceSearchUiState(" Dam 1, Amsterdam ", isSearching = true), state)

        finder.respond(dam)
        assertEquals(PlaceSearchUiState(" Dam 1, Amsterdam ", answer = dam), state)

        vm.onAnswered()
        assertEquals(PlaceSearchUiState(" Dam 1, Amsterdam "), state)
    }

    @Test
    fun nothingIsLookedUpWithoutText() {
        vm.edit("  ")
        vm.search()

        assertEquals(emptyList<String>(), finder.asked)
        assertEquals(PlaceSearchUiState("  "), state)
    }

    @Test
    fun anAnswerThatComesAfterTheUserTookOverIsIgnored() {
        vm.edit("Dam")
        vm.search()

        vm.stop()
        finder.respond(dam)

        assertEquals(PlaceSearchUiState("Dam"), state)
    }

    @Test
    fun theNextOneToLookForAPlaceBeginsAnew() {
        vm.edit("Dam")
        vm.search()
        finder.respond(dam)

        vm.clear()

        assertEquals(PlaceSearchUiState(), state)
    }
}
