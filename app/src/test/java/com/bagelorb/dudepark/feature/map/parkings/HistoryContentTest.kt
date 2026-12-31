package com.bagelorb.dudepark.feature.map.parkings

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.TestTheme
import com.bagelorb.dudepark.core.testing.shoot
import com.bagelorb.dudepark.core.ui.PinColor
import com.bagelorb.dudepark.core.ui.PinIcon
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.domain.history.HistoryEntry
import com.bagelorb.dudepark.domain.history.HistoryFilter
import com.bagelorb.dudepark.domain.history.HistoryItem
import com.bagelorb.dudepark.domain.history.OfVehicle
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.Trip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What the card of the history says and does. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h800dp-xhdpi")
@Category(TestKind.Screen::class)
class HistoryContentTest {
    private val looks = mapOf(
        Transport.VEHICLE to PinLook(PinIcon.CAR, PinColor.BLUE), Transport.BICYCLE to PinLook(PinIcon.BICYCLE, PinColor.GREEN),
    )
    private val red = Vehicle(1, Transport.VEHICLE, 0, "Red car", color = "red")
    private val van = Vehicle(2, Transport.VEHICLE, 1, "Van", icon = "van")
    private val bike = Vehicle(3, Transport.BICYCLE, 2)
    private val calls = mutableListOf<String>()

    private fun trip(hour: Int, transport: Transport, vehicle: Vehicle?, ended: Boolean = true): HistoryEntry {
        val start = 1_767_250_800_000 - (24 - hour) * 3_600_000L
        val end = start + 1_620_000
        val way = listOf(Place(52.0, 5.0), Place(52.05, 5.0))
        val trip = Trip(transport, way.take(1), start, way.last(), end, ended)
        val pin = vehicle?.let { ParkPin(hour.toLong(), end, 52.05, 5.0, transport, 0, vehicle = it) }
        return HistoryEntry(HistoryItem(transport.activityClass, start, end, way, trip), pin)
    }

    private val entries = listOf(
        trip(20, Transport.VEHICLE, red), trip(17, Transport.VEHICLE, null), trip(12, Transport.BICYCLE, bike), trip(9, Transport.VEHICLE, van),
        trip(8, Transport.VEHICLE, red),
    )
    private var state by mutableStateOf(
        HistoryUiState(HistoryFilter(OfVehicle.Any), looks, onMap = 10, listOf(red, van, bike), entries, isLoading = false),
    )
    private val actions = HistoryActions(
        onShow = { calls += "show $it" }, onToggle = { calls += "toggle $it" }, onSelect = { calls += "select $it" },
        onAssign = { calls += "assign ${it?.name}" }, onParking = { calls += "parking $it" },
    )

    private fun host() = ComposeHost { TestTheme { HistoryContent(state, rememberLazyListState(), actions) {} } }

    private fun ComposeHost.texts() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }

    private fun ComposeHost.press(label: String) {
        val node = nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } || node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains(label) }
        generateSequence(node) { it.parent }.first { it.config.contains(SemanticsActions.OnClick) }.config[SemanticsActions.OnClick].action!!.invoke()
        idle()
    }

    private fun select(index: Int) {
        state = state.copy(filter = state.filter.copy(kept = entries[index].item.key))
    }

    @Test
    fun aRowSaysWithWhatAndHowFar() {
        val host = host()
        host.shoot("history-all")

        assertTrue(host.texts().toString(), host.texts().containsAll(listOf("All trips", "Red car · 5.6 km", "Unassigned · 5.6 km")))
        host.press("Unassigned · 5.6 km")
        assertEquals("select ${entries[1].item.key}", calls.single())
    }

    @Test
    fun aMissedTripIsGivenToAVehicleOfItsKindWithOnePress() {
        select(1)
        val host = host()
        host.shoot("history-selected-unassigned")

        assertFalse("it was by car", "Bicycle" in host.texts())
        assertFalse("there is no parking to show", "Parking" in host.texts())
        host.press("Van")
        assertEquals("assign Van", calls.single())
    }

    @Test
    fun aTripOfAVehicleCanBeUnassignedAndLeadsToItsParking() {
        state = state.copy(filter = HistoryFilter(OfVehicle.One(1)), entries = entries.filter { it.vehicle == red })
        select(0)
        val host = host()
        host.shoot("history-selected")

        host.press("Unassigned")
        host.press("Parking")
        assertEquals(listOf("assign null", "parking 20"), calls)
    }

    @Test
    fun theChipsSayWhatTheyAreFor() {
        select(1)

        assertTrue("Choose the vehicle" in host().texts())
    }

    @Test
    fun aTripThatGoesOnIsOfNothingYet() {
        val going = trip(21, Transport.VEHICLE, null, ended = false)
        state = state.copy(filter = HistoryFilter(OfVehicle.Any, kept = going.item.key), entries = listOf(going))

        assertFalse("Red car" in host().texts())
    }

    @Test
    fun itSaysThatItIsLookingAndThatThereIsNothing() {
        state = state.copy(entries = emptyList(), isLoading = true)
        val loading = host()
        loading.shoot("history-loading")
        assertFalse("No trips" in loading.texts())

        state = state.copy(isLoading = false)
        val empty = host()
        empty.shoot("history-empty")
        assertTrue("No trips" in empty.texts())
    }

    @Test
    fun theMenusHaveEveryVehicleAndWhatIsNoTrip() {
        val host = ComposeHost { TestTheme { Column { VehicleChoices(state, actions.onShow) } } }
        host.shoot("history-vehicles")
        listOf("Van", "Unassigned", "All trips").forEach { host.press(it) }

        assertEquals(listOf("show ${OfVehicle.One(2)}", "show ${OfVehicle.None}", "show ${OfVehicle.Any}"), calls)
        calls.clear()

        state = state.copy(filter = state.filter.copy(also = setOf(ActivityClass.STILL)))
        val also = ComposeHost { TestTheme { Column { AlsoChoices(state, actions.onToggle) } } }
        also.shoot("history-also")
        listOf("Walking", "Standing still").forEach { also.press(it) }
        assertEquals(listOf("toggle ON_FOOT", "toggle STILL"), calls)
    }

    @Test
    fun theSelectedTripStandsOutOnTheMap() {
        assertEquals(TripLine.Emphasis.NORMAL, lineOf(entries[0], state).emphasis)
        select(0)

        assertEquals(listOf(TripLine.Emphasis.SELECTED, TripLine.Emphasis.FADED), entries.take(2).map { lineOf(it, state).emphasis })
        assertEquals("the colour of the vehicle", PinColor.RED.argb, lineOf(entries[0], state).color)
    }

    /** The rows are only laid out anew when the window is drawn. */
    private fun ComposeHost.settle() = repeat(4) {
        idle()
        view.draw(Canvas(Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)))
        idle()
    }

    @Test
    fun theNewestStayInViewWhileMoreIsFound() {
        val found = (20 downTo 14).map { trip(it, Transport.VEHICLE, red) }
        state = state.copy(entries = emptyList(), isLoading = true)
        lateinit var list: LazyListState
        val host = ComposeHost { TestTheme { HistoryContent(state, rememberLazyListState().also { list = it }, actions) {} } }
        host.settle()

        listOf(state.copy(entries = found), state.copy(entries = found, isLoading = false)).forEach {
            state = it
            host.settle()
            assertEquals(0, list.firstVisibleItemIndex)
        }
    }

    @Test
    fun aListThatFitsTheCardLooksUpMore() {
        state = state.copy(entries = entries.take(2))
        val seen = mutableListOf<Int>()
        val host = ComposeHost {
            TestTheme {
                val list = rememberLazyListState()
                LookUpMore(list) { seen += it }
                HistoryContent(state, list, actions) {}
            }
        }
        host.settle()
        assertEquals("it can't be scrolled to them", 1, seen.last())

        state = state.copy(entries = entries + (2..7).reversed().map { trip(it, Transport.VEHICLE, red) })
        host.settle()
        assertEquals("until it can", 1, seen.last())
    }
}
