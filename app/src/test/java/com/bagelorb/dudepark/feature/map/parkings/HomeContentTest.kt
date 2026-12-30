package com.bagelorb.dudepark.feature.map.parkings

import android.app.Application
import android.content.Intent
import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.toSize
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.parkings.ParkingUndo
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.FakeLocationSource
import com.bagelorb.dudepark.core.testing.FakePlaceFinder
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.TestTheme
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.render
import com.bagelorb.dudepark.core.testing.shoot
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.core.ui.PinColor
import com.bagelorb.dudepark.core.ui.PinIcon
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.core.vehicles.PinsUndo
import com.bagelorb.dudepark.domain.parkings.CurrentParkings
import com.bagelorb.dudepark.domain.parkings.LastTrip
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.SwapOption
import com.bagelorb.dudepark.feature.tracking.TrackingBannerContent
import com.bagelorb.dudepark.feature.tracking.TrackingUiState
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The home screen's sheet as one sees and presses it, without the map under it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h800dp-xhdpi")
@Category(TestKind.Screen::class)
class HomeContentTest {
    private val looks = mapOf(
        Transport.VEHICLE to PinLook(PinIcon.CAR, PinColor.BLUE), Transport.BICYCLE to PinLook(PinIcon.BICYCLE, PinColor.GREEN),
    )
    private val now = System.currentTimeMillis()
    private val redCar = Vehicle(1, Transport.VEHICLE, 0, "Red car", color = "red")
    private val car = Parking(ParkingSource.Pin(1), now - 7_200_000, Place(52.0, 5.0), Transport.VEHICLE, vehicle = redCar)
    private val ride = ParkingSource.RideEnd(Transport.VEHICLE, now - 9_000_000, Place(52.1, 5.0))
        .let { Parking(it, it.timeMillis, it.place, it.transport, stayed = Duration.ofMinutes(6)) }

    /** What is detected while the location is changed; null while still looking. */
    private var found: List<Parking>? = listOf(ride)
    private var state by mutableStateOf(stateOf(CurrentParkings(listOf(car))))
    private val calls = mutableListOf<String>()
    private val snackbar = SnackbarHostState()
    private val map = ParkingMapState()
    private val choosing = ChooserViewModels(
        MyLocationViewModel(FakeLocationSource(), flowOf(null), testSettingsRepository()),
        PlaceSearchViewModel(FakePlaceFinder(), testSettingsRepository()),
    )

    private fun stateOf(parkings: CurrentParkings) = HomeUiState(parkings, looks = looks, ring = testRingRules).let { it.copy(shown = it.answers.firstOrNull()) }

    private val trip = LastTrip(now - 9_000_000, now - 7_200_000, listOf(Place(52.0, 5.0), Place(52.1, 5.0)))

    /** What the shown one can be instead. */
    private var swap = SwapState()

    private fun aboutOf(parking: Parking): AboutParking {
        val vehicle = VehicleEdits(VehicleUiState("Red car", PinLook(PinIcon.CAR, PinColor.RED)), {}, {}, {}, {}, {}, PicturePicker({}, {}))
        val details = DetailsEdits({ enter(HomeMode.CHANGE_LOCATION) }, {}, {}, {}, PicturePicker({}, {}))
        val edits = ParkingEdits(SwapEdits({ calls += "swap" }, {}), details, vehicle, changesWhatLeft = true, onRemoveVehicle = { calls += "remove" })
        return AboutParking(ParkingUiState(parking, TripSearch.Done(trip), looks = looks, ring = testRingRules, swap = swap), DetailsUiState(), edits)
    }

    /** What the view model does on a change of mode. */
    private fun enter(mode: HomeMode) {
        calls += mode.name
        val back = if (state.mode == HomeMode.DETAILS) HomeMode.DETAILS else HomeMode.ANSWER
        state = state.copy(mode = mode, back = back, others = found.takeIf { mode == HomeMode.CHANGE_LOCATION }, picked = null)
    }

    private fun host(banner: @Composable () -> Unit = {}, onFind: (() -> Unit)? = { calls += "find" }) = ComposeHost {
        TestTheme {
            HomeContent(
                state,
                HomeSheetActions(
                    onChoose = { calls += "choose" },
                    onMode = ::enter,
                    onItWasHere = { calls += "was ${it.timeMillis}" },
                    onPick = {
                        calls += "pick ${it.timeMillis}"
                        state = state.copy(picked = it)
                    },
                    onUnfold = {
                        calls += "unfold"
                        map.bringInView(state.others)
                    },
                    onSet = { calls += "park" },
                    onAdd = { calls += "add" },
                    onFind = onFind,
                ),
                HomeLinks({ calls += "add" }, { calls += "history" }, { calls += "settings" }, null),
                snackbar,
                state.shown?.let(::aboutOf),
                banner = banner,
            ) {
                if (state.mode == HomeMode.CHANGE_LOCATION) {
                    LocationChooser(map, RingOnMap(map, testRingRules), state.shown?.look(looks), choosing, { state = state.copy(picked = null) }, Modifier.testTag("map"))
                }
            }
        }
    }

    private fun ComposeHost.texts() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }

    private fun ComposeHost.descriptions() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }

    /** What reacts to a press on the first text or icon called [label]. */
    private fun ComposeHost.pressable(label: String): SemanticsNode {
        val node = nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } || node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains(label) }
        return generateSequence(node) { it.parent }.first { it.config.contains(SemanticsActions.OnClick) }
    }

    private fun ComposeHost.press(label: String) {
        pressable(label).config[SemanticsActions.OnClick].action!!.invoke()
        idle()
    }

    @Test
    fun changingTheLocationListsTheDetectedPlacesOnceUnfolded() {
        val host = host()
        host.shoot("home")
        assertTrue("Red car" in host.texts())
        assertFalse("Other places" in host.texts())

        host.press("Show details")
        host.press("Change location")
        host.shoot("home-change")
        assertEquals(HomeMode.CHANGE_LOCATION, state.mode)
        assertTrue(host.texts().containsAll(listOf("Set here", "Cancel", "Detected places", "1")))
        assertFalse("collapsed", "Car? · stayed 6 min" in host.texts())

        host.press("Show detected places")
        host.shoot("home-change-places")
        assertEquals("the map shows them too", "unfold", calls.last())
        host.press("Car? · stayed 6 min")
        assertEquals("pick ${ride.timeMillis}", calls.last())
        assertTrue("no page", "Set here" in host.texts())
        host.press("Set here")
        assertEquals("park", calls.last())
        host.back()
        assertEquals("back folds the list first", HomeMode.CHANGE_LOCATION, state.mode)
        assertFalse("Car? · stayed 6 min" in host.texts())
    }

    @Test
    fun leavingWithTheListUnfoldedDoesNotKeepThePlacesInView() {
        val host = host()
        host.press("Show details")
        host.press("Change location")
        host.press("Show detected places")
        assertEquals(1, map.inView.size)

        host.press("Cancel")

        assertTrue(map.inView.isEmpty())
    }

    @Test
    fun placesThatAreLookedForAgainWhileTheListIsOpenDoNotZoomTheMapAgain() {
        val host = host()
        host.press("Show details")
        host.press("Change location")
        host.press("Show detected places")
        state = state.copy(others = null)
        host.idle()
        state = state.copy(others = listOf(ride))
        host.idle()
        assertEquals(1, calls.count { it == "unfold" })

        host.press("Hide detected places")
        host.press("Show detected places")
        assertEquals(2, calls.count { it == "unfold" })
    }

    @Test
    fun theDetectedPlacesRowSaysThatItSearchesOrFoundNothing() {
        found = null
        val host = host()
        host.press("Show details")
        host.press("Change location")
        assertTrue(host.texts().containsAll(listOf("Detected places", "Searching…")))

        state = state.copy(others = emptyList())
        host.idle()
        host.shoot("home-change-none")
        assertTrue("None" in host.texts())
        assertFalse("Show detected places" in host.descriptions())
    }

    @Test
    fun theDetailsAreTheRaisedSheetAndNotAnotherScreenAndLeaveTheTripToTheMap() {
        val host = host()
        assertFalse("Details" in host.texts())

        host.press("Show details")
        host.shoot("home-details")

        assertEquals(HomeMode.DETAILS, state.mode)
        assertTrue("Change location" in host.texts())
        assertTrue(host.texts().none { "trip" in it || "11.1 km" in it })
        assertEquals("said once", 1, host.texts().count { it == "Navigate" })
        assertFalse("the sheet does that", "Show location" in host.texts())
        host.press("Hide details")
        assertEquals(HomeMode.ANSWER, state.mode)
    }

    private fun ComposeHost.boundsOf(text: String) =
        nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } }.boundsInWindow

    @Test
    fun whatPutsAWrongParkingRightIsNextToNavigateOnlyInTheRaisedSheet() {
        swap = SwapState(listOf(SwapOption.New))
        val corrections = listOf("Swap vehicle", "Change location")
        val host = host()
        assertTrue("in the way of finding it", host.texts().none { it in corrections })

        host.press("Show details")
        render(host.view) // the sheet finds its place when it is drawn
        host.shoot("home-details-swap")

        val row = (listOf("Navigate") + corrections).map { host.boundsOf(it) }
        assertEquals("next to it", row[0].center.y, row[1].center.y, 1f)
        assertEquals("in this order, on more rows with large text", row, row.sortedWith(compareBy({ it.center.y.toInt() }, { it.left })))
        assertTrue("above the details", row.all { it.bottom < host.boundsOf("Parking situation").top })
        corrections.forEach { label -> assertEquals("once", 1, host.texts().count { it == label }) }
    }

    @Test
    fun theListToSwapWithOpensRightBelowTheButtonsAndTheButtonOrAChoiceClosesIt() {
        swap = SwapState(listOf(SwapOption.New))
        val host = host()
        host.press("Show details")
        host.press("Swap vehicle")
        host.shoot("home-swap")
        assertTrue(host.boundsOf("Choose the vehicle").top < host.boundsOf("Parking situation").top)

        host.press("Swap vehicle")
        assertFalse("New vehicle" in host.texts())

        host.press("Swap vehicle")
        host.press("Change location")
        host.press("Cancel")
        assertFalse("moving it ends choosing", "New vehicle" in host.texts())

        host.press("Swap vehicle")
        host.press("New vehicle")
        assertEquals("swap", calls.last())
        assertFalse("New vehicle" in host.texts())
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi")
    fun onANarrowPhoneTheButtonsWrapAndTheSheetStillGoesDownToTheAnswer() {
        swap = SwapState(listOf(SwapOption.New))
        val host = host()
        fun navigateBottom(): Float {
            render(host.view)
            return host.boundsOf("Navigate").bottom
        }
        val low = navigateBottom()
        host.press("Show details")
        render(host.view)
        host.shoot("home-details-narrow")
        assertTrue(listOf("Swap vehicle", "Change location").all { host.boundsOf(it).right <= host.view.width })

        host.press("Hide details")
        host.idle()

        assertEquals(low, navigateBottom())
    }

    @Test
    @Config(qualifiers = "w400dp-h400dp-xhdpi") // low, so that there is something to scroll
    fun theListToSwapWithComesIntoViewWhenTheDetailsWereScrolled() {
        swap = SwapState(listOf(SwapOption.New))
        val host = host()
        fun scroll() = host.nodes().first { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }.config
        host.press("Show details")
        scroll()[SemanticsActions.ScrollBy].action!!.invoke(0f, 200f)
        host.idle()
        assertTrue(scroll()[SemanticsProperties.VerticalScrollAxisRange].value() > 0f)

        host.press("Swap vehicle")

        assertEquals(0f, scroll()[SemanticsProperties.VerticalScrollAxisRange].value())
    }

    @Test
    fun theIconIsEditedInTheRaisedSheetOnlyAndBackClosesTheEditorFirst() {
        val host = host()
        assertFalse("the answer is for finding it", "Edit vehicle" in host.descriptions())
        fun nameLeft(): Float {
            render(host.view) // the sheet is placed when it is drawn
            return host.nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Red car" } }.boundsInWindow.left
        }
        val left = nameLeft()

        host.press("Show details")
        assertEquals("nothing shifts when the pencil comes", left, nameLeft())
        host.press("Edit vehicle")
        host.shoot("home-vehicle")
        assertEquals(HomeMode.DETAILS, state.mode)
        assertTrue("Colour" in host.texts())

        host.back()
        assertEquals(HomeMode.DETAILS to false, state.mode to ("Colour" in host.texts()))
        host.back()
        assertEquals(HomeMode.ANSWER, state.mode)
    }

    @Test
    fun theLocationIsChangedUnderTheLoweredSheetAndBackOrCancelLeadToWhereOneCameFrom() {
        val host = host()
        host.press("Show details")
        host.press("Change location")
        assertFalse("Change location" in host.texts())
        host.back()
        assertEquals(HomeMode.DETAILS, state.mode)

        host.press("Change location")
        host.press("Cancel")
        assertEquals(HomeMode.DETAILS, state.mode)
    }

    @Test
    fun navigateHandsTheExactPlaceToAMapsApp() {
        host().press("Navigate")

        val intent = shadowOf(ApplicationProvider.getApplicationContext<Application>()).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("geo:52,5?q=52,5(Parked%20here)", intent.dataString)
    }

    @Test
    fun atTheFirstOpenOneAddsAVehicleOrLetsTheAppFindIt() {
        state = HomeUiState(CurrentParkings(), looks = looks, ring = testRingRules)
        val host = host()
        host.shoot("home-empty")

        host.press("Add vehicle")
        host.press("Start tracking")

        assertEquals(listOf("add", "find"), calls)
    }

    @Test
    fun aPlaceIsPickedOnTheMapWhenNothingIsKnown() {
        state = HomeUiState(CurrentParkings(), looks = looks, ring = testRingRules)
        val host = host(onFind = null)

        host.press("Set location")
        host.shoot("home-set-location")
        host.press("Set here")
        assertEquals("park", calls.last())
        host.press("Cancel")
        assertEquals(HomeMode.ANSWER, state.mode)
    }

    @Test
    fun whatWasLeftIsNotSaidToBeThere() {
        val left = car.copy(leftMillis = now - 600_000)
        state = stateOf(CurrentParkings(emptyList(), listOf(left)))

        state = state.copy(latestLoc = aLoc(latitude = 52.01, time = Instant.ofEpochMilli(now)))

        val host = host()
        host.shoot("home-left")
        assertTrue(host.texts().any { it.startsWith("Left: ") })
        assertTrue("no way to where it no longer is", host.texts().none { it == "Navigate" || "from where" in it })
        host.press("Show details")
        host.shoot("home-details-left")
        assertFalse("Navigate" in host.texts())
        assertTrue("also what left can be put elsewhere", "Change location" in host.texts())
        host.press("Hide details")
        host.press("Mark as parked")
        assertEquals("was ${car.timeMillis}", calls.last())
    }

    @Test
    fun theAnswerTellsHowFarItIs() {
        state = state.copy(latestLoc = aLoc(latitude = 52.01, time = Instant.ofEpochMilli(now)))

        val host = host()
        host.shoot("home-distance")

        assertTrue("${host.texts()}", host.texts().any { "1.1 km" in it })
    }

    @Test
    fun theBannerLeavesTheAnswerInView() {
        val host = host(banner = { TrackingBannerContent(TrackingUiState(isLoaded = true), {}, {}) })
        host.shoot("home-banner")

        assertTrue(host.texts().containsAll(listOf("Start tracking", "Red car", "Navigate")))
    }

    @Test
    fun manyVehiclesAndALongNameStillLeaveRoomForNavigate() {
        val long = "Grandmother's old dark green Volvo station wagon"
        val names = listOf(long, "Van", "Bicycle", "Moped", "Borrowed car", "Trailer")
        val all = names.mapIndexed { i, name ->
            car.copy(source = ParkingSource.Pin(i + 1L), vehicle = redCar.copy(id = i + 1L, name = name, color = PinColor.entries[i].option))
        }
        state = stateOf(CurrentParkings(all))

        val host = host()
        host.shoot("home-many")

        assertTrue(host.texts().containsAll(names + "Navigate"))
        render(host.view) // the sheet is placed when it is drawn
        val second = host.nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Van" } }
        assertTrue("one sees that there are more", second.boundsInWindow.width == second.size.width.toFloat() && second.size.width > 0)
    }

    /** The colour at the head of the pin in the middle, whose tip is the middle of the map. */
    private fun ComposeHost.middlePin(): Int {
        val chooser = nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == "map" }.boundsInWindow.center
        return render(view).getPixel(chooser.x.toInt(), chooser.y.toInt() - 14 * 2) // below the logo, in the drop's own colour
    }

    @Test
    fun whileTheLocationIsChangedThePinInTheMiddleIsThatOfTheVehicle() {
        val host = host()
        state = state.copy(mode = HomeMode.CHANGE_LOCATION)
        host.idle()
        assertEquals(PinColor.RED.argb, host.middlePin())

        // It stands there once it is set: not faded as what left, nor see-through as a guess.
        state = stateOf(CurrentParkings(emptyList(), emptyList(), listOf(car.copy(vehicle = null)))).copy(mode = HomeMode.CHANGE_LOCATION)
        host.idle()
        assertEquals(PinColor.BLUE.argb, host.middlePin())
    }

    @Test
    fun theNumberOfADetectedPlaceFitsItsCircleWithLargeText() {
        found = List(12) { ride.copy(timeMillis = ride.timeMillis - it) }
        state = state.copy(mode = HomeMode.CHANGE_LOCATION, others = found)
        val host = ComposeHost {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                Column { DetectedPlaces(found, null, {}, {}) }
            }
        }
        host.press("Show detected places")

        val number = host.nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "10" } }
        val circle = checkNotNull(number.layoutInfo.parentInfo)
        val (width, height) = number.size // not its bounds, as those end where the list does
        // The corners of the digits, which are lower than their line, are within the circle.
        assertTrue("$width x $height in ${circle.width}", Math.hypot(width.toDouble(), height * 0.6) < circle.width)
    }

    @Test
    fun allMyVehiclesAreThereToChooseAndAGuessAsksInsteadOfTells() {
        val van = car.copy(source = ParkingSource.Pin(2), vehicle = redCar.copy(id = 2, name = "Van", icon = "van", color = "purple"), leftMillis = now)
        val guess = car.copy(source = ParkingSource.Pin(3), vehicle = null)
        state = stateOf(CurrentParkings(listOf(car), listOf(van), listOf(guess)))
        val host = host()
        host.shoot("home-vehicles")

        assertEquals(listOf("Red car", "Van", "Car?"), host.texts().take(3))
        state = state.copy(shown = state.answers[2])
        host.idle()
        host.shoot("home-guess")
        assertTrue(host.texts().none { "robably" in it })
    }

    /** Of the whole element, also of the part that is scrolled out of view. */
    private fun ComposeHost.pressableBounds(label: String) = pressable(label).let { Rect(it.positionInWindow, it.size.toSize()) }

    @Test
    fun addingAVehicleIsTheLastInTheListAlsoWithOnlyOne() {
        val host = host()

        val vehicle = host.pressableBounds("Red car")
        val add = host.pressableBounds("Add vehicle")
        assertTrue("$add is right after $vehicle", add.left >= vehicle.right && add.center.y in vehicle.top..vehicle.bottom)
        assertEquals("nowhere else", 1, host.descriptions().count { it == "Add vehicle" })
        host.press("Add vehicle")
        assertEquals("add", calls.last())
    }

    @Test
    fun addingAVehicleStaysInViewAfterManyVehicles() {
        val names = listOf("Red car", "Van of the neighbours", "Cargo bike", "Camper", "Old bicycle")
        state = stateOf(CurrentParkings(names.mapIndexed { i, name -> car.copy(source = ParkingSource.Pin(i + 1L), vehicle = redCar.copy(id = i + 1L, name = name)) }))
        val host = host()
        render(host.view) // the sheet finds its place when it is drawn
        host.idle()
        host.shoot("home-many-vehicles")
        val add = host.pressableBounds("Add vehicle")
        assertTrue("$add is in view", add.right <= host.view.width && add.width >= 64)

        host.nodes().first { it.config.contains(SemanticsProperties.HorizontalScrollAxisRange) }.config[SemanticsActions.ScrollBy].action!!.invoke(10_000f, 0f)
        host.idle()
        render(host.view)
        host.shoot("home-many-vehicles-end")

        assertEquals("it doesn't move", add, host.pressableBounds("Add vehicle"))
        assertTrue("the last vehicle is before it", host.pressableBounds(names.last()).right <= add.left)
    }

    @Test
    fun whileTrackingRunsTheEmptyHomeCanSetALocation() {
        state = HomeUiState(CurrentParkings(), looks = looks, ring = testRingRules)
        val host = host(onFind = null)
        host.press("Set location")
        assertEquals(HomeMode.CHANGE_LOCATION, state.mode)
    }

    @Test
    fun aTrackedVehicleIsRemovedBesideItsNameWhileItIsEdited() {
        val host = host()
        assertFalse("the answer is only about where it is", "Remove vehicle" in host.descriptions())

        host.press("Show details")
        assertFalse("nor would it be clear beside the parking", "Remove vehicle" in host.descriptions())

        host.press("Edit vehicle")
        host.press("Remove vehicle")
        assertEquals("remove", calls.last())

        host.press("Change location")
        assertFalse("Remove vehicle" in host.descriptions())
    }

    @Test
    fun aGuessIsNoVehicleToRemove() {
        val untracked = redCar.copy(name = null, color = null, isTracked = false)
        for (vehicle in listOf(null, untracked)) {
            state = stateOf(CurrentParkings(guesses = listOf(car.copy(vehicle = vehicle))))
            val host = host()
            host.press("Show details")
            host.press("Edit vehicle")
            assertFalse("Remove vehicle" in host.descriptions())
        }
    }

    @Test
    fun aLongNameLeavesRoomToRemoveTheVehicle() {
        val long = redCar.copy(name = "The old red station wagon of my grandparents", plate = "AB-123-C")
        state = stateOf(CurrentParkings(listOf(car.copy(vehicle = long))))
        val host = host()
        host.press("Show details")
        host.press("Edit vehicle")
        host.shoot("home-vehicle-long")

        val bin = host.nodes().first { "Remove vehicle" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
        assertTrue("${bin.boundsInWindow}", bin.boundsInWindow.width >= 48 && bin.boundsInWindow.right <= host.view.width)
    }

    @Test
    fun theSnackbarSaysWhichVehicleWasRemoved() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        fun said(vehicle: Vehicle) =
            context.outcomeText(ParkingEdit(ParkingUndo.Removed(PinsUndo(emptyList(), emptyList(), emptyList(), emptySet(), vehicle)), ParkingEdit.Kind.REMOVED))

        assertEquals("Red car removed", said(redCar))
        assertEquals("Van removed", said(redCar.copy(name = null, icon = "van")))
        assertEquals("That edit isn't possible", context.outcomeText(ParkingEdit(null, ParkingEdit.Kind.REMOVED)))
    }

    @Test
    fun historyAndSettingsAreOnePressAway() {
        val host = host()
        host.press("Parking history")
        host.press("Settings")

        assertEquals(listOf("history", "settings"), calls.takeLast(2))
    }

    @Test
    fun backGoesFromChangingTheLocationToTheAnswer() {
        val host = host()
        state = state.copy(mode = HomeMode.CHANGE_LOCATION)
        host.idle()
        host.back()
        assertEquals(HomeMode.ANSWER, state.mode)
    }

    @Test
    fun theAnswerHasTheNumberPlateOfTheVehicle() {
        val vehicle = Vehicle(1, Transport.VEHICLE, 0, "Volvo", plate = "AB-123-C")
        state = stateOf(CurrentParkings(listOf(car.copy(vehicle = vehicle))))

        val host = host()
        host.shoot("home-plate")

        assertTrue("AB-123-C" in host.texts())
    }

    @Test
    fun askingAboutGuessesTakesTheAnswerAndWhetherToAskAgain() {
        val answers = mutableListOf<Pair<Boolean, Boolean>>()
        val host = ComposeHost { TestTheme { HideGuessesQuestion { hides, asksAgain -> answers += hides to asksAgain } } }

        host.press("Hide guesses")
        host.press("Don't ask again")
        host.press("Show guesses")

        assertEquals(listOf(true to true, false to false), answers)
    }

    @Test
    fun theAddressBarIsThereInsteadOfWhatLeadsElsewhereWhileTheLocationIsChanged() {
        val host = host()
        assertFalse("Address or place" in host.texts())
        host.press("Show details")

        host.press("Change location")

        assertTrue(host.descriptions().containsAll(listOf("Search", "My location")))
        assertTrue(host.descriptions().none { it in listOf("Add vehicle", "Parking history", "Settings") })
        host.press("Cancel")
        assertTrue("Settings" in host.descriptions())
    }

    @Test
    fun draggingTheMapLetsGoOfThePickedPlace() {
        val host = host()
        host.press("Show details")
        host.press("Change location")
        state = state.copy(picked = ride)
        host.idle()

        map.onPan()

        assertEquals(null, state.picked)
    }

    /** The address bar is on the map, and one types in it. */
    @Test
    fun theMapOfAddingKeepsHalfOfWhatTheKeyboardLeaves() {
        val places = List(5) { car.copy(source = ParkingSource.Pin(it + 3L), vehicle = null) }
        val adding = AddVehicleUiState(places = places, looks = looks, ring = testRingRules)
        var mapHeight = 0
        val host = ComposeHost {
            TestTheme {
                MapAndForm(
                    map = { Box(Modifier.fillMaxSize().onSizeChanged { mapHeight = it.height }) },
                    form = { AddVehicleContent(adding, AddVehicleActions({}, {}, {}, {}, {}, {})) },
                )
            }
        }
        host.press("Show detected places")
        val keyboard = 600
        val insets = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboard)).build()
        ViewCompat.dispatchApplyWindowInsets(host.view, insets)
        host.idle()

        assertTrue("$mapHeight", mapHeight in (host.view.height - keyboard) / 2 - 1 until host.view.height - keyboard)
    }

    @Test
    fun addingOffersTheDetectedPlacesAsChangingTheLocationDoes() {
        val guess = car.copy(source = ParkingSource.Pin(3), vehicle = null)
        val picked = mutableListOf<Parking>()
        val adding = AddVehicleUiState("Red car", places = listOf(guess, ride), chosen = guess, looks = looks, ring = testRingRules)
        val actions = AddVehicleActions({}, { calls += it }, { calls += it.name }, { picked += it }, { calls += "unfold" }, { calls += "add" })
        val host = ComposeHost { TestTheme { AddVehicleContent(adding, actions) } }
        assertFalse("collapsed", "Car? · stayed 6 min" in host.texts())

        host.press("Show detected places")
        host.shoot("add")
        assertTrue("Number plate" in host.texts())
        host.press("Car? · stayed 6 min")
        host.press("Van")
        host.press("Add here")

        assertEquals(listOf(ride), picked)
        assertEquals(listOf("unfold", "VAN", "add"), calls)
    }

    /** The scaffold puts it at the edge of the screen while the sheet is up. */
    @Test
    fun theSnackbarOfTheRaisedSheetIsAboveTheNavigationBar() {
        val host = host()
        val bars = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 96)).build()
        ViewCompat.dispatchApplyWindowInsets(host.view, bars)
        host.press("Show details")

        MainScope().launch { snackbar.showSnackbar("Vehicle swapped", "Undo", duration = SnackbarDuration.Indefinite) }
        host.idle()

        val undo = host.nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Undo" } }
        assertTrue("${undo.boundsInWindow}", undo.boundsInWindow.bottom <= host.view.height - 96)
    }

    /** The room for the navigation bar is below whatever is lowest, not between the answer and the details, where it is a blank band. */
    @Test
    fun theDetailsOfTheRaisedSheetStartRightBelowTheAnswer() {
        val host = host()
        val bar = 96
        val bars = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, bar)).build()
        ViewCompat.dispatchApplyWindowInsets(host.view, bars)
        fun bottomOf(button: String) = generateSequence(host.nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == button } }) { it.parent }
            .first { it.config.contains(SemanticsActions.OnClick) }.boundsInWindow.bottom
        fun detailsTop() = host.nodes().first { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }.boundsInWindow.top

        host.press("Show details")
        render(host.view) // the sheet is placed where it is raised to when it is drawn
        assertTrue("${detailsTop() - bottomOf("Change location")}", detailsTop() - bottomOf("Change location") < bar)

        host.press("Hide details")
        render(host.view)
        assertTrue("${bottomOf("Navigate")}", bottomOf("Navigate") <= host.view.height - bar)
    }

    @Test
    fun theSheetIsDraggedUpAndDownAlsoAboveANavigationBar() {
        val host = host()
        val bars = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 96)).build()
        ViewCompat.dispatchApplyWindowInsets(host.view, bars)
        fun drag(by: Float) {
            render(host.view)
            val name = host.nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Red car" } }
            val (x, y) = name.boundsInWindow.center
            host.touch(MotionEvent.ACTION_DOWN, x, y)
            (1..10).forEach { host.touch(MotionEvent.ACTION_MOVE, x, y + by * it / 10) }
            host.touch(MotionEvent.ACTION_UP, x, y + by)
            render(host.view)
            host.idle()
        }

        drag(-600f)
        assertEquals(HomeMode.DETAILS, state.mode)
        drag(600f)
        assertEquals(HomeMode.ANSWER, state.mode)
    }

    @Test
    fun loweringTheSheetEndsTypingTheNote() {
        val host = host()
        fun focused() = host.nodes().any { it.config.getOrNull(SemanticsProperties.Focused) == true && it.config.contains(SemanticsActions.SetText) }
        host.press("Show details")
        host.nodes().first { it.config.contains(SemanticsActions.SetText) }.config[SemanticsActions.RequestFocus].action!!.invoke()
        host.idle()
        assertTrue(focused())

        host.press("Hide details")

        assertFalse(focused())
    }
}
