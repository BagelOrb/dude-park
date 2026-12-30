package com.bagelorb.dudepark.feature.map.parkings

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.toSize
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.TestTheme
import com.bagelorb.dudepark.core.testing.render
import com.bagelorb.dudepark.core.testing.shoot
import com.bagelorb.dudepark.domain.parkings.CurrentParkings
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.pins.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The list of vehicles in the home screen's sheet, with adding another one at its end. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h800dp-xhdpi")
@Category(TestKind.Screen::class)
class HomeVehiclesTest {
    private var added = 0

    private var state by mutableStateOf(HomeUiState(looks = emptyMap(), ring = testRingRules))

    /** Vehicles in the order in which they were added, the last one parked first of all, as when it was added there. */
    private fun show(vararg names: String, shown: String = names.first()) {
        val parkings = names.mapIndexed { i, name ->
            val vehicle = Vehicle(i + 1L, Transport.VEHICLE, i * 1_000L, name, color = "red")
            Parking(ParkingSource.Pin(i + 1L), System.currentTimeMillis() + i, Place(52.0, 5.0), Transport.VEHICLE, vehicle = vehicle)
        }
        state = state.copy(current = CurrentParkings(parkings.reversed()), shown = parkings.first { it.vehicle?.name == shown })
    }

    private fun host(vararg names: String, shown: String = names.first()): ComposeHost {
        show(*names, shown = shown)
        val actions = HomeSheetActions({}, {}, {}, {}, {}, {}, onAdd = { added++ }, onFind = null)
        val host = ComposeHost {
            TestTheme { HomeContent(state, actions, HomeLinks({}, {}, {}, null), SnackbarHostState(), about = null) {} }
        }
        host.settle()
        return host
    }

    /** The sheet finds its place when it is drawn, and what scrolls after that is drawn there the next time. */
    private fun ComposeHost.settle() = repeat(2) {
        idle()
        render(view)
    }

    private fun SemanticsNode.isCalled(label: String) = config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } ||
        label in config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()

    /** What reacts to a press on the first text or icon called [label]. */
    private fun ComposeHost.pressable(label: String): SemanticsNode =
        generateSequence(nodes().first { it.isCalled(label) }) { it.parent }.first { it.config.contains(SemanticsActions.OnClick) }

    /** Of the whole element, also of the part that is scrolled out of view. */
    private fun ComposeHost.boundsOf(label: String) = pressable(label).let { Rect(it.positionInWindow, it.size.toSize()) }

    @Test
    fun addingAVehicleIsTheLastInTheListAlsoWithOnlyOne() {
        val host = host("Red car")

        val vehicle = host.boundsOf("Red car")
        val add = host.boundsOf("Add vehicle")
        assertTrue("$add is right after $vehicle", add.left >= vehicle.right && add.center.y in vehicle.top..vehicle.bottom)
        assertEquals("nowhere else", 1, host.nodes().count { it.isCalled("Add vehicle") })
        host.pressable("Add vehicle").config[SemanticsActions.OnClick].action!!.invoke()
        assertEquals(1, added)
    }

    @Test
    fun addingAVehicleScrollsAlongAsTheLastOfManyVehicles() {
        val host = host("Red car", "Van of the neighbours", "Cargo bike", "Camper", "Old bicycle")
        host.shoot("home-many-vehicles")
        val add = host.boundsOf("Add vehicle")
        assertTrue("$add is after the last", add.left >= host.boundsOf("Old bicycle").right)
        assertTrue("$add is out of view until one scrolls", add.left >= host.view.width)

        val list = host.nodes().first { it.config.contains(SemanticsProperties.HorizontalScrollAxisRange) }
        list.config[SemanticsActions.ScrollBy].action!!.invoke(10_000f, 0f)
        host.settle()
        host.shoot("home-many-vehicles-end")

        val scrolled = host.boundsOf("Add vehicle")
        assertTrue("$scrolled is in view", scrolled.right <= host.view.width && scrolled.width >= 64)
        assertTrue("still after the last", scrolled.left >= host.boundsOf("Old bicycle").right)
    }

    @Test
    fun aNewVehicleIsTheLastBeforeThePlusAndInView() {
        val names = arrayOf("Red car", "Van of the neighbours", "Cargo bike", "Camper", "Old bicycle")
        val host = host(*names)

        show(*names, "New moped", shown = "New moped")
        host.settle()
        host.shoot("home-new-vehicle")

        val new = host.boundsOf("New moped")
        val others = names.map { host.boundsOf(it).left }
        assertEquals("in the order they were added", others.sorted(), others)
        assertTrue("$new is after them", new.left >= host.boundsOf(names.last()).right)
        assertTrue("before the plus", new.right <= host.boundsOf("Add vehicle").left)
        assertTrue("$new is in view", new.left >= 0 && new.right <= host.view.width)
        val add = host.boundsOf("Add vehicle")
        assertTrue("$add too, for the next one", add.right <= host.view.width)
    }

    @Test
    fun whatIsShownIsInViewWhenHomeOpens() {
        val host = host("Red car", "Van of the neighbours", "Cargo bike", "Camper", "Old bicycle", shown = "Old bicycle")

        val shown = host.boundsOf("Old bicycle")
        assertTrue("$shown", shown.left >= 0 && shown.right <= host.view.width)
    }

    @Test
    fun aGuessComesBeforeTheVehiclesSoThatTheNewestIsLast() {
        val host = host("Red car", "Van")
        val guess = Parking(ParkingSource.Pin(9), System.currentTimeMillis(), Place(52.1, 5.0), Transport.BICYCLE)
        state = state.copy(current = state.current?.copy(guesses = listOf(guess)))
        host.settle()

        val lefts = listOf("Bicycle?", "Red car", "Van", "Add vehicle").map { host.boundsOf(it).left }
        assertEquals(lefts.sorted(), lefts)
    }
}
