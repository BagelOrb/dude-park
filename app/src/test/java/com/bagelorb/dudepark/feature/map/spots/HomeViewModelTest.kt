package com.bagelorb.dudepark.feature.map.spots

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.spots.SpotActions
import com.bagelorb.dudepark.core.spots.SpotUndo
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.pins.PinChanges
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.SwapOption
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.GeoPoint
import com.bagelorb.dudepark.feature.map.cameraFor
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.ViewModel::class)
class HomeViewModelTest {
    private val day = SpotDay()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.watched(vm: HomeViewModel = day.homeViewModel()) =
        vm.also { backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { it.uiState.collect {} } }

    private val HomeViewModel.state get() = uiState.value

    @Test
    fun theNewestSpotIsShownAndAnotherCanBeChosen() = runTest {
        day.addPin()
        day.addPin(2, east = 6_000.0, transport = Transport.BICYCLE, minutesAgo = 50)
        val vm = watched()
        assertEquals(SpotSource.Pin(1), vm.state.shown?.source)

        vm.choose(vm.state.answers[1])

        assertEquals(SpotSource.Pin(2), vm.state.shown?.source)
    }

    @Test
    fun thePlacesAreDetectedOnlyWhileTheLocationIsChanged() = runTest {
        day.record()
        day.addPin()
        val vm = watched()
        assertNull(vm.state.others)

        vm.setMode(HomeMode.CHANGE_LOCATION)
        assertEquals(1, vm.state.others?.size)
        assertEquals(listOf(SpotMarker.Numbered::class, SpotMarker.Pin::class), markersOf(vm.state).map { it::class })
        assertNull("the ring is there instead", markersOf(vm.state).last().accuracyMeters)

        vm.setMode(HomeMode.ANSWER)
        assertNull(vm.state.others)
    }

    @Test
    fun changingTheLocationEndsWhenItsSpotGoesAway() = runTest {
        day.record()
        day.vehicles.add(Vehicle(0, Transport.VEHICLE, 0, "Red car"))
        val vm = watched()

        vm.outcomes.test {
            vm.placeAt(Place(52.5, 5.5))
            val placed = awaitItem()
            vm.choose(checkNotNull(vm.state.shown))
            vm.setMode(HomeMode.CHANGE_LOCATION)
            vm.undo(placed) // its snackbar is still there

            assertEquals(HomeMode.ANSWER, vm.state.mode)
            assertNull("no numbers on the map of the answer", vm.state.others)
            day.addPin(7, vehicle = day.vehicles.stored.single())
            assertEquals("doesn't open by itself", HomeMode.ANSWER, vm.state.mode)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun itWasHereReplacesTheShownSpotAndUndoBringsItBack() = runTest {
        day.record()
        day.addPin()
        day.pins.linkVehicles(500.0)
        val vm = watched()
        vm.setMode(HomeMode.CHANGE_LOCATION)
        val right = vm.state.others!!.single()

        vm.outcomes.test {
            vm.correctTo(right)

            assertEquals(right.place, vm.state.shown?.place)
            assertEquals(1, vm.state.answers.size)
            assertEquals(HomeMode.ANSWER, vm.state.mode)
            vm.undo(awaitItem())
        }
        assertEquals(SpotSource.Pin(1), vm.state.shown?.source)
    }

    @Test
    fun aPlaceIsPointedOutAsParkedNow() = runTest {
        val vm = watched()
        vm.setMode(HomeMode.CHANGE_LOCATION)

        vm.placeAt(Place(52.5, 5.5))

        assertEquals(day.clock.millis(), vm.state.shown?.timeMillis)
        assertEquals(Place(52.5, 5.5), vm.state.shown?.place)
        assertEquals(HomeMode.ANSWER, vm.state.mode)
    }

    @Test
    fun aSpotThatWasLeftIsNotRemovedByPointingOutANewOne() = runTest {
        day.addPin()
        day.pins.apply(com.bagelorb.dudepark.domain.pins.PinChanges(mapOf(1L to day.clock.millis()), emptySet(), emptyList()))
        val vm = watched()
        assertEquals(day.clock.millis(), vm.state.shown?.leftMillis)

        vm.placeAt(Place(52.5, 5.5))

        assertEquals(PinRemoval.By.TRIP, day.pins.stored.first { it.id == 1L }.removal?.by)
    }

    @Test
    fun aRefusedCorrectionSaysSo() = runTest {
        val refusing = object : SpotActions by day.actions {
            override suspend fun parkedAt(vehicle: Vehicle, place: Place, timeMillis: Long): SpotUndo? = null
        }
        val vm = watched(HomeViewModel(day.finder, refusing, day.vehicleActions, day.locs.observeLatest(), day.settings, day.clock, SavedStateHandle()))

        vm.outcomes.test {
            vm.placeAt(Place(52.5, 5.5))
            assertEquals(SpotEdit(null), awaitItem())
        }
    }

    @Test
    fun pointingOutAnotherPlaceMovesTheVehicleThatIsShownOnly() = runTest {
        day.vehicles.add(Vehicle(0, Transport.VEHICLE, 0, "Red car"))
        day.vehicles.add(Vehicle(0, Transport.VEHICLE, 1, "Van"))
        val (car, van) = day.vehicles.stored
        day.addPin(1, east = 0.0, vehicle = car)
        day.addPin(2, east = 6_000.0, minutesAgo = 50, vehicle = van)
        val vm = watched()
        vm.choose(vm.state.answers[1])

        vm.placeAt(Place(52.5, 5.5))

        assertEquals("Van" to Place(52.5, 5.5), vm.state.shown?.let { it.vehicle?.name to it.place })
        assertEquals(setOf("Red car", "Van"), vm.state.answers.map { it.vehicle?.name }.toSet())
    }

    @Test
    fun nothingIsClaimedBeforeTheStoredSpotsAreRead() {
        assertNull(cameraOf(day.homeViewModel().uiState.value, null))
    }

    @Test
    fun undoingTheRemovalOfAnOldMarkLeavesTheAnswerAlone() = runTest {
        val old = checkNotNull(day.marks.add(1_000, LatLon(52.1, 5.1), null))
        day.clock.advance(Duration.ofMinutes(1))
        val vm = watched()
        vm.placeAt(Place(52.5, 5.5))
        val answer = vm.state.answers

        day.clock.advance(Duration.ofMinutes(1))
        val undo = checkNotNull(day.actions.remove(ParkingSpot(SpotSource.Mark(old.id), 1_000, Place(52.1, 5.1), null)))
        day.actions.undo(undo)

        assertEquals(answer, vm.state.answers)
    }

    @Test
    fun aVehicleStaysTheOneShownWhenItLeavesAndCanBeSaidToBeThereStill() = runTest {
        day.vehicles.add(Vehicle(0, Transport.VEHICLE, 0, "Red car"))
        day.vehicles.add(Vehicle(0, Transport.VEHICLE, 1, "Van"))
        val (car, van) = day.vehicles.stored
        day.addPin(1, east = 0.0, vehicle = car)
        day.addPin(2, east = 6_000.0, minutesAgo = 50, vehicle = van)
        val vm = watched()
        vm.choose(vm.state.answers[1])

        day.pins.apply(com.bagelorb.dudepark.domain.pins.PinChanges(mapOf(2L to day.clock.millis()), emptySet(), emptyList()))
        assertEquals("Van" to day.clock.millis(), vm.state.shown?.let { it.vehicle?.name to it.leftMillis })

        vm.correctTo(checkNotNull(vm.state.shown))
        assertEquals(SpotSource.Pin(2) to null, vm.state.shown?.let { it.source to it.leftMillis })
    }

    /** From before the app asked which vehicle it was. */
    @Test
    fun correctingAParkingMarkIsAboutTheOnlyVehicleThereIs() = runTest {
        add("Red car")
        day.clock.advance(Duration.ofMinutes(1))
        day.marks.add(day.clock.millis(), LatLon(52.1, 5.1), note = null)
        val vm = watched()
        assertEquals(SpotSource.Mark(1), vm.state.shown?.source)

        vm.placeAt(Place(52.5, 5.5))

        assertEquals(listOf("Red car"), day.vehicles.stored.map { it.name })
        assertEquals("Red car", vm.state.shown?.vehicle?.name)
    }

    /** The app missed a drive of my car: its trip got a pin of its own. */
    @Test
    fun theGuessOnHomeIsAmongTheDetectedPlacesOfMyVehicles() = runTest {
        day.vehicles.add(Vehicle(0, Transport.VEHICLE, 0, "Red car"))
        day.addPin(1, east = 0.0, minutesAgo = 600, vehicle = day.vehicles.stored.first())
        day.addPin(2)
        val vm = watched()
        assertEquals("the tracked one first", SpotSource.Pin(1), vm.state.shown?.source)

        vm.setMode(HomeMode.CHANGE_LOCATION)
        assertEquals(listOf(SpotSource.Pin(2)), vm.state.others?.map { it.source })
        assertEquals("and once on the map", 2, markersOf(vm.state).size)

        vm.choose(vm.state.answers.first { it.vehicle?.isTracked != true })
        vm.setMode(HomeMode.CHANGE_LOCATION)
        assertEquals("not beside itself", emptyList<SpotSource>(), vm.state.others?.map { it.source })
    }

    @Test
    fun theEndOfADriveIsNotWhereMyOnlyBicycleStands() = runTest {
        day.vehicles.add(Vehicle(0, Transport.BICYCLE, 0, "Gazelle"))
        day.addPin(3, east = 0.0, transport = Transport.BICYCLE, vehicle = day.vehicles.stored.single())
        day.addPin(1)
        day.marks.add(day.clock.millis(), LatLon(52.1, 5.1), note = null)
        val vm = watched()
        vm.choose(vm.state.answers.first { it.source is SpotSource.Mark })

        vm.correctTo(checkNotNull(vm.state.current?.spots?.first { it.source == SpotSource.Pin(1) }))

        assertEquals(Transport.VEHICLE to true, vm.state.shown?.vehicle?.let { it.transport to it.isTracked })
        assertEquals(SpotSource.Pin(3), vm.state.answers.single { it.vehicle?.name == "Gazelle" }.source)
    }

    @Test
    fun myVehicleComesBeforeAGuessAlsoWhenItLeft() = runTest {
        day.vehicles.add(Vehicle(0, Transport.VEHICLE, 0, "Red car"))
        day.addPin(2)
        val vm = watched()
        day.addPin(1, east = 0.0, minutesAgo = 600, vehicle = day.vehicles.stored.first { it.name == "Red car" })
        day.addPin(3, minutesAgo = 5)
        day.pins.apply(PinChanges(mapOf(1L to day.clock.millis()), emptySet(), emptyList()))
        assertEquals(listOf("Red car", null), vm.state.answers.map { it.vehicle?.name })
        assertEquals("left", day.clock.millis(), vm.state.shown?.leftMillis)
    }

    /** Adds a car that stands since before the last drive, north of everything else and further on for each. */
    private suspend fun add(name: String) {
        val since = day.clock.millis() - Duration.ofHours(10).toMillis()
        day.actions.parkedAt(Vehicle(0, Transport.VEHICLE, 0, name), Place(53.0 + day.vehicles.stored.size, 5.0), since)
    }

    @Test
    fun aVehicleThatWasThereAlreadyIsNothingToAskAboutButANewOneIsShownAndIs() = runTest {
        add("Van")
        val vm = watched()
        assertFalse(vm.state.asksToHideGuesses)

        add("Red car")

        assertTrue(vm.state.asksToHideGuesses)
        assertEquals("Red car", vm.state.shown?.vehicle?.name)
    }

    @Test
    fun hidingGuessesHidesThemAndIsNotAskedAnyMore() = runTest {
        day.addPin()
        val vm = watched()
        add("Red car")

        vm.answerHideGuesses(hides = true, asksAgain = true)

        assertEquals(listOf("Red car"), vm.state.answers.map { it.vehicle?.name })
        add("Van")
        assertFalse("there are no guesses", vm.state.asksToHideGuesses)
    }

    @Test
    fun guessesCanStayWithoutBeingAskedAgain() = runTest {
        day.addPin()
        val vm = watched()
        add("Red car")
        vm.answerHideGuesses(hides = false, asksAgain = false)

        add("Van")

        assertFalse(vm.state.asksToHideGuesses)
        assertEquals("the guess is still there", 3, vm.state.answers.size)
    }

    @Test
    fun claimingAGuessAsksTooAndARemovedVehicleIsGone() = runTest {
        day.addPin()
        val vm = watched()
        vm.correctTo(checkNotNull(vm.state.shown))
        assertTrue(vm.state.asksToHideGuesses)

        day.vehicleActions.remove(checkNotNull(vm.state.shown?.vehicle).id)

        assertFalse(vm.state.asksToHideGuesses)
        assertTrue(vm.state.answers.none { it.vehicle?.isTracked == true })
    }

    @Test
    fun takingBackAClaimIsNothingToAskAboutAlsoWithAnotherVehicle() = runTest {
        add("Van")
        day.addPin()
        val vm = watched()
        vm.choose(vm.state.answers.last())
        vm.outcomes.test {
            vm.correctTo(checkNotNull(vm.state.shown))
            assertTrue(vm.state.asksToHideGuesses)

            vm.undo(awaitItem())
        }

        assertFalse(vm.state.asksToHideGuesses)
    }

    /** My red car at pin 1 and my van at pin 2, both still there. */
    private suspend fun twoTracked() {
        day.vehicles.add(Vehicle(0, Transport.VEHICLE, 0, "Red car"))
        day.vehicles.add(Vehicle(0, Transport.VEHICLE, 1, "Van"))
        val (car, van) = day.vehicles.stored
        day.addPin(1, east = 0.0, vehicle = car)
        day.addPin(2, east = 6_000.0, minutesAgo = 50, vehicle = van)
    }

    private val HomeViewModel.shows get() = state.shown?.source to state.mode

    @Test
    fun choosingWhatIsParkedOpensItsDetails() = runTest {
        twoTracked()
        val vm = watched()
        assertEquals("where it is comes first", HomeMode.ANSWER, vm.state.mode)

        vm.choose(vm.state.answers[1])
        assertEquals(SpotSource.Pin(2) to HomeMode.DETAILS, vm.shows)
    }

    @Test
    fun theDetailsShowTheWholeTripAndTheAnswerOnlyTheSpot() = runTest {
        day.addPin()
        val vm = watched()
        val spot = checkNotNull(vm.state.shown).place.toGeoPoint()
        val way = listOf(GeoPoint(spot.latitude + 0.1, spot.longitude), spot)
        assertEquals(CameraTarget.Single(spot), cameraOf(vm.state, null, way))
        assertEquals("under way", cameraFor(way), cameraOf(vm.state, null, way, isUnderWay = true))

        vm.setMode(HomeMode.DETAILS)
        assertEquals(cameraFor(way), cameraOf(vm.state, null, way))
        assertEquals("no trip", CameraTarget.Single(spot), cameraOf(vm.state, null))
    }

    @Test
    fun removingTheSpotClosesItsDetailsAndUndoBringsItBack() = runTest {
        twoTracked()
        val vm = watched()
        vm.choose(vm.state.answers[1])

        vm.outcomes.test {
            vm.removeSpot()

            assertEquals(HomeMode.ANSWER, vm.state.mode)
            assertTrue(vm.state.current!!.spots.none { it.source == SpotSource.Pin(2) })
            vm.undo(awaitItem())
        }
        assertEquals(SpotSource.Pin(2), vm.state.shown?.source)
    }

    @Test
    fun aCarWhoseOnlySpotIsRemovedIsGoneAndUndoBringsItBackWithoutAskingAboutGuesses() = runTest {
        twoTracked()
        day.addPin(3, transport = Transport.BICYCLE)
        val vm = watched()
        vm.choose(vm.state.answers[1])

        vm.outcomes.test {
            vm.removeSpot()
            assertEquals(listOf("Red car", null), vm.state.answers.map { it.vehicle?.name })

            vm.undo(awaitItem())
        }

        assertEquals("Van", vm.state.shown?.vehicle?.name)
        assertFalse("it is not a new one", vm.state.asksToHideGuesses)
    }

    @Test
    fun theOnlyCarIsStillMeantAfterItsSpotIsRemoved() = runTest {
        add("Red car")
        val vm = watched()
        vm.removeSpot()
        assertNull(vm.state.shown)

        vm.placeAt(Place(52.5, 5.5))

        assertEquals("Red car" to Place(52.5, 5.5), vm.state.shown?.let { it.vehicle?.name to it.place })
        assertEquals(1, day.vehicles.stored.size)
    }

    @Test
    fun claimingAGuessAgainAfterUndoAsksAgain() = runTest {
        day.addPin()
        day.pins.linkVehicles(500.0)
        val vm = watched()
        vm.outcomes.test {
            vm.correctTo(checkNotNull(vm.state.shown))
            vm.undo(awaitItem())
        }
        assertFalse(vm.state.asksToHideGuesses)

        vm.correctTo(checkNotNull(vm.state.shown))

        assertTrue(vm.state.asksToHideGuesses)
    }

    @Test
    fun theDetailsStayAtTheSpotThatGetsAnotherVehicleAndWhenThatIsUndone() = runTest {
        twoTracked()
        val vm = watched()
        vm.choose(vm.state.answers[1])

        vm.outcomes.test {
            vm.swap(SwapOption.New)

            assertEquals(SpotSource.Pin(2) to HomeMode.DETAILS, vm.shows)
            assertFalse(vm.state.shown?.vehicle?.name == "Van")
            vm.undo(awaitItem())
        }
        assertEquals(SpotSource.Pin(2) to HomeMode.DETAILS, vm.shows)
        assertEquals("Van", vm.state.shown?.vehicle?.name)
    }

    @Test
    fun claimingAGuessInItsDetailsKeepsThemOpenAndAsksAboutGuessesOnlyAfterwards() = runTest {
        add("Van")
        day.addPin()
        val vm = watched()
        vm.choose(vm.state.answers.last())

        day.vehicleActions.edit(1) { it.copy(name = "Red car") }

        assertEquals(SpotSource.Pin(1) to HomeMode.DETAILS, vm.shows)
        assertEquals("Red car", vm.state.shown?.vehicle?.name)
        assertFalse(vm.state.asksToHideGuesses)
        vm.setMode(HomeMode.ANSWER)
        assertTrue(vm.state.asksToHideGuesses)
        assertEquals("Red car", vm.state.shown?.vehicle?.name)
    }

    /** Android may end the app while the camera app is in front. */
    @Test
    fun theDetailsAreStillOpenAfterTheAppWasEnded() = runTest {
        twoTracked()
        val saved = SavedStateHandle()
        val vm = watched(day.homeViewModel(saved))
        vm.choose(vm.state.answers[1])

        assertEquals(SpotSource.Pin(2) to HomeMode.DETAILS, watched(day.homeViewModel(saved)).shows)
        vm.setMode(HomeMode.ANSWER)
        assertEquals(HomeMode.ANSWER, watched(day.homeViewModel(saved)).state.mode)
    }

    @Test
    fun undoingAPlaceInTheDetailsStaysWithTheVehicle() = runTest {
        twoTracked()
        val vm = watched()
        vm.choose(vm.state.answers[1])

        vm.outcomes.test {
            vm.placeAt(Place(52.5, 5.5))
            vm.setMode(HomeMode.DETAILS)

            vm.undo(awaitItem())
        }

        assertEquals("Van" to SpotSource.Pin(2), vm.state.shown?.vehicle?.name to vm.state.shown?.source)
    }

    /** What the detected places are for when the app thought that the car made the trip of a bus. */
    @Test
    fun aCarThatABusSeemedToTakeGoesBackToWhereItStoodForDays() = runTest {
        day.vehicles.add(Vehicle(0, Transport.VEHICLE, 0, "Red car"))
        day.addPin(1, east = 0.0, minutesAgo = 5 * 24 * 60, vehicle = day.vehicles.stored.single())
        day.pins.apply(PinChanges(mapOf(1L to day.clock.millis() - 45 * 60_000), emptySet(), emptyList()))
        day.addPin(2, vehicle = day.vehicles.stored.single())
        val vm = watched()

        vm.setMode(HomeMode.CHANGE_LOCATION)
        vm.correctTo(checkNotNull(vm.state.others?.single { it.source == SpotSource.Pin(1) }))

        assertEquals(SpotSource.Pin(1) to "Red car", vm.state.shown?.let { it.source to it.vehicle?.name })
        assertEquals("it stands there", null, vm.state.shown?.leftMillis)
        assertEquals("once", 1, vm.state.answers.count { it.vehicle?.name == "Red car" })
    }

    private val moves = mutableListOf<Pair<SpotSource, Place>>()

    private fun HomeViewModel.set(centre: Place?) = setLocation(centre) { spot, place -> moves += spot.source to place }

    @Test
    fun aDetectedPlaceThatIsChosenBecomesTheLocationWithItsTime() = runTest {
        day.record()
        day.addPin()
        day.pins.linkVehicles(500.0)
        val vm = watched()
        vm.setMode(HomeMode.CHANGE_LOCATION)
        val right = vm.state.others!!.single()

        vm.pick(right)
        assertEquals(right, vm.state.picked)
        vm.outcomes.test {
            vm.set(Place(52.5, 5.5))

            assertEquals(right.place to right.timeMillis, vm.state.shown?.let { it.place to it.timeMillis })
            assertEquals(HomeMode.ANSWER, vm.state.mode)
            vm.undo(awaitItem())
        }
        assertEquals(SpotSource.Pin(1), vm.state.shown?.source)
        assertTrue(moves.isEmpty())
    }

    @Test
    fun aPointByHandMovesWhatIsStillThereAndLeadsBack() = runTest {
        day.addPin()
        val vm = watched()
        vm.setMode(HomeMode.DETAILS)
        vm.setMode(HomeMode.CHANGE_LOCATION)
        vm.pick(ride())
        vm.pick(null)

        vm.set(Place(52.5, 5.5))

        assertEquals(listOf(SpotSource.Pin(1) to Place(52.5, 5.5)), moves)
        assertEquals(HomeMode.DETAILS, vm.state.mode)
    }

    @Test
    fun aPointByHandForWhatLeftIsWhereItIsParkedNow() = runTest {
        day.addPin()
        day.pins.apply(PinChanges(mapOf(1L to day.clock.millis()), emptySet(), emptyList()))
        day.clock.advance(Duration.ofMinutes(1))
        val vm = watched()
        vm.setMode(HomeMode.CHANGE_LOCATION)

        vm.set(Place(52.5, 5.5))

        assertEquals(Place(52.5, 5.5) to day.clock.millis(), vm.state.shown?.let { it.place to it.timeMillis })
        assertTrue(moves.isEmpty())
    }

    @Test
    fun leavingGoesBackToWhereOneCameFromAndForgetsTheChosenPlace() = runTest {
        day.addPin()
        val vm = watched()
        vm.setMode(HomeMode.CHANGE_LOCATION)
        assertEquals(HomeMode.ANSWER, vm.state.back)
        vm.pick(ride())
        vm.setMode(vm.state.back)

        vm.setMode(HomeMode.DETAILS)
        vm.setMode(HomeMode.CHANGE_LOCATION)
        assertEquals(HomeMode.DETAILS, vm.state.back)
        assertNull(vm.state.picked)
    }

    private suspend fun optionsOf(pin: Long) = day.vehicleActions.swapOptions(pin).first()

    @Test
    fun choosingAnotherVehicleInsteadSwapsThemAndStaysWithTheOneThatWasToGoElsewhere() = runTest {
        twoTracked()
        val vm = watched()
        val (one, other) = vm.state.answers
        val before = vm.state.answers.map { it.key to it.place }.toSet()
        vm.choose(one)
        vm.setMode(HomeMode.CHANGE_LOCATION)

        vm.outcomes.test {
            vm.chooseInstead(other, optionsOf((one.source as SpotSource.Pin).id))

            assertEquals(one.key to HomeMode.DETAILS, vm.state.shown?.key to vm.state.mode)
            assertEquals(setOf(one.key to other.place, other.key to one.place), vm.state.answers.map { it.key to it.place }.toSet())
            val edit = awaitItem()
            assertEquals(SpotEdit.Kind.SWAPPED, edit.kind)
            vm.undo(edit)
        }
        assertEquals(before, vm.state.answers.map { it.key to it.place }.toSet())
        assertEquals(one.key to HomeMode.DETAILS, vm.state.shown?.key to vm.state.mode)
    }

    @Test
    fun afterASwapWhileChangingTheLocationTheSameVehicleIsRestoredAlsoWhenUndone() = runTest {
        twoTracked()
        val saved = SavedStateHandle()
        val vm = watched(day.homeViewModel(saved))
        val (one, other) = vm.state.answers
        vm.choose(one)
        vm.setMode(HomeMode.CHANGE_LOCATION)
        var swaps = 0

        vm.outcomes.test {
            vm.chooseInstead(other, optionsOf((one.source as SpotSource.Pin).id), onSwap = { swaps++ })
            assertEquals(one.key, watched(day.homeViewModel(saved)).state.shown?.key)

            vm.undo(awaitItem())
        }
        assertEquals(one.key to HomeMode.DETAILS, watched(day.homeViewModel(saved)).state.let { it.shown?.key to it.mode })
        assertEquals(1, swaps)
    }

    @Test
    fun choosingTheSameVehicleLeavesAsIfItsLocationWasNeverToChange() = runTest {
        twoTracked()
        val vm = watched()
        vm.choose(vm.state.answers[1])
        val before = vm.state
        vm.setMode(HomeMode.CHANGE_LOCATION)
        vm.pick(ride())

        vm.chooseInstead(checkNotNull(vm.state.shown), optionsOf(2))

        assertEquals(before, vm.state.copy(picked = null, back = before.back))
    }

    @Test
    fun aBicycleIsNoCarToSwapWith() = runTest {
        day.addPin(1)
        day.addPin(2, transport = Transport.BICYCLE)
        val vm = watched()
        vm.choose(vm.state.answers.first { it.transport == Transport.VEHICLE })
        vm.setMode(HomeMode.CHANGE_LOCATION)

        vm.chooseInstead(vm.state.answers.first { it.transport == Transport.BICYCLE }, optionsOf(1))

        assertEquals(HomeMode.CHANGE_LOCATION, vm.state.mode)
    }

    private fun ride(): ParkingSpot {
        val source = SpotSource.RideEnd(Transport.VEHICLE, 1_000, Place(52.1, 5.1))
        return ParkingSpot(source, source.timeMillis, source.place, source.transport)
    }
}
