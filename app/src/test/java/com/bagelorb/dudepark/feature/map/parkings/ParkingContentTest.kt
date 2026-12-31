package com.bagelorb.dudepark.feature.map.parkings

import android.graphics.Bitmap
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Picture
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.TestTheme
import com.bagelorb.dudepark.core.testing.shoot
import com.bagelorb.dudepark.core.ui.PinColor
import com.bagelorb.dudepark.core.ui.PinIcon
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.domain.parkings.LastTrip
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.SwapOption
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The words of the details of a parking and of the history. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h800dp-xhdpi")
@Category(TestKind.Screen::class)
class ParkingContentTest {
    private val looks = mapOf(
        Transport.VEHICLE to PinLook(PinIcon.CAR, PinColor.BLUE), Transport.BICYCLE to PinLook(PinIcon.BICYCLE, PinColor.GREEN),
    )
    private val parkedAt = System.currentTimeMillis() - 7_200_000
    private val car = Parking(ParkingSource.Pin(1), parkedAt, Place(52.0, 5.0), Transport.VEHICLE)

    private fun textsOf(name: String, content: @Composable () -> Unit): List<String> {
        val host = ComposeHost { TestTheme { content() } }
        host.shoot(name)
        return host.nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
    }

    private val vehicle = VehicleEdits(VehicleUiState("Volvo", PinLook(PinIcon.VAN, PinColor.RED)), {}, {}, {}, {}, {}, PicturePicker({}, {}))

    @Composable
    private fun Content(state: ParkingUiState, details: DetailsUiState = DetailsUiState()) {
        val edits = ParkingEdits(SwapEdits({}, {}), DetailsEdits({}, {}, {}, {}, PicturePicker({}, {})), vehicle)
        ParkingContent(state, details, edits, TripOnMap(false) {})
    }

    private fun detailsOf(state: ParkingUiState) = textsOf("parking") { Content(state) }

    @Test
    fun onlyWhatIsStoredCanGetANoteAndAPhotoAndOnlyWhatIsThereCanBeMoved() {
        val offers = listOf("Take photo", "Change location")
        fun offered(parking: Parking): List<String> {
            val host = ComposeHost { TestTheme { Content(ParkingUiState(parking, looks = looks, ring = testRingRules)) } }
            assertTrue("an icon", offers.first() !in host.texts())
            return (host.descriptions() + host.entries()).filter { it in offers }
        }

        assertEquals(offers, offered(car))
        assertEquals(listOf("Take photo"), offered(car.copy(leftMillis = parkedAt + 1)))
        assertEquals(emptyList<String>(), offered(car.copy(source = ParkingSource.RideEnd(Transport.VEHICLE, parkedAt, car.place))))
    }

    @Test
    fun onlyWhatIsStillThereCanBeShared() {
        fun canShare(isParkedNow: Boolean): Boolean {
            val state = ParkingUiState(car, looks = looks, ring = testRingRules, isParkedNow = isParkedNow)
            return "Share" in ComposeHost { TestTheme { Content(state) } }.descriptions()
        }

        assertTrue(canShare(isParkedNow = true))
        assertFalse("somebody would be sent to where it no longer is", canShare(isParkedNow = false))
    }

    @Test
    fun theNoteAndThePhotoAreUnderOneHeadingThatNamesThemBoth() {
        val jpeg = ByteArrayOutputStream().also { Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        val details = DetailsUiState(photo = Picture(jpeg.toByteArray()))
        val host = ComposeHost { TestTheme { Content(ParkingUiState(car, looks = looks, ring = testRingRules), details) } }
        fun top(label: String) = host.nodes().first { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } ||
                label in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }.positionInWindow.y

        val downwards = listOf("Parking situation", "Photo of the parking", "Take photo", "Note, such as the level or the row")

        assertEquals(downwards, downwards.sortedBy(::top))
    }

    @Test
    fun theDetailsNameTheVehicleAndLeaveItsTripToTheMap() {
        val volvo = car.copy(vehicle = Vehicle(1, Transport.VEHICLE, 0, name = "Volvo", color = "red"))
        val trip = LastTrip(parkedAt - 5_400_000, parkedAt, listOf(Place(52.0, 5.0), Place(52.1, 5.0)))

        val texts = textsOf("parking-trip") { Content(ParkingUiState(volvo, TripSearch.Done(trip), looks = looks, ring = testRingRules)) }

        assertTrue(texts.containsAll(listOf("Volvo", "Show trip")))
        assertTrue("$texts", texts.none { it == "Last trip" || "11.1 km" in it })
        assertFalse("a wrong parking is corrected, not removed", "Remove spot" in texts)
        assertTrue("Detection settings" !in texts)
        for (search in listOf(TripSearch.Running, TripSearch.Done(null))) {
            val without = detailsOf(ParkingUiState(volvo, search, looks = looks, ring = testRingRules))
            assertTrue("$without", without.none { "trip" in it })
        }
    }

    @Test
    fun theNumberPlateIsReadWithoutOpeningTheEditor() {
        val volvo = car.copy(vehicle = Vehicle(1, Transport.VEHICLE, 0, name = "Volvo", plate = "AB-123-C"))

        assertTrue("AB-123-C" in detailsOf(ParkingUiState(volvo, looks = looks, ring = testRingRules)))
    }

    @Test
    fun aPinOffersToSwapItsVehicleAndListsTheOthers() {
        val fiat = ParkPin(2, parkedAt - 60_000, 52.001, 5.0, Transport.VEHICLE, 0, vehicle = Vehicle(2, Transport.VEHICLE, 0, "Fiat"))
        val van = SwapOption.Unparked(Vehicle(3, Transport.VEHICLE, 0, icon = "van", color = "purple"))
        val left = fiat.copy(id = 4, removal = PinRemoval(parkedAt, PinRemoval.By.TRIP), vehicle = null)
        val state = ParkingUiState(car, looks = looks, ring = testRingRules, swap = SwapState(listOf(SwapOption.Other(fiat), SwapOption.Other(left), van, SwapOption.New)))
        fun hostOf(state: ParkingUiState) = ComposeHost { TestTheme { Content(state) } }
        val host = hostOf(state)
        host.shoot("parking")
        assertEquals(listOf("Swap vehicle", "Change location"), host.entries())
        val before = host.nodes().size
        host.click("Swap vehicle")
        host.shoot("parking-swap")
        assertEquals("the page stays as it is", before, host.nodes().size)
        val texts = host.nodes(host.windows().last()).flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }

        val names = listOf("Fiat", "Car", "Van", "New vehicle")
        assertEquals(names, texts.filter { it in names })
        assertTrue(texts[texts.indexOf("Fiat") + 1].endsWith("111 m from here"))
        assertTrue(texts[texts.indexOf("Car") + 1].startsWith("Under way since"))
        assertEquals("Cancel", texts.last())

        assertEquals("a parking can't be deleted", listOf("Change location"), hostOf(ParkingUiState(car, looks = looks, ring = testRingRules)).entries())
    }

    private fun ComposeHost.icon() = button("Edit vehicle")

    private fun ComposeHost.descriptions() = nodesOfAll().flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }

    private fun ComposeHost.texts() = nodesOfAll().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }

    private fun ComposeHost.click(node: SemanticsNode?) {
        checkNotNull(node?.config?.getOrNull(SemanticsActions.OnClick)?.action).invoke()
        idle()
    }

    private fun ComposeHost.button(label: String) =
        nodesOfAll().firstOrNull { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf(label) }
            ?.let { node -> generateSequence(node) { it.parent }.first { it.config.contains(SemanticsActions.OnClick) } }

    /** The entries of the menu beside the name, which stays open; none when there is no menu. */
    private fun ComposeHost.entries(): List<String> {
        val before = texts()
        click(button("Vehicle options") ?: return emptyList())
        return texts().drop(before.size)
    }

    private fun ComposeHost.click(text: String) = click(
        nodesOfAll().first { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.children.any { child -> child.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true }
        },
    )

    @Test
    fun theIconOpensTheNameLogoColourAndPictureInAPopup() {
        val offers = listOf("Name", "Number plate", "Picture", "Logo", "Colour")
        val host = ComposeHost { TestTheme { Content(ParkingUiState(car, looks = looks, ring = testRingRules)) } }
        assertTrue(host.texts().none { it in offers })

        host.click(host.icon())
        host.shoot("vehicle")
        assertTrue(host.texts().containsAll(offers))
        assertTrue("icons", host.texts().none { "picture" in it })
        assertEquals(listOf("Choose picture", "Take picture"), host.descriptions().filter { "picture" in it })

        val closes = listOf<() -> Unit>({ host.click("Done") }, { host.back() })
        for ((i, close) in closes.withIndex()) {
            close()
            assertTrue("$i", host.texts().none { it in offers })
            host.click(host.icon())
            assertTrue("$i", host.texts().containsAll(offers))
        }
    }

    @Test
    fun onlyTheEditorIsOpenAgainAfterAndroidEndedTheApp() {
        var isThere by mutableStateOf(true)
        val state = ParkingUiState(car, looks = looks, ring = testRingRules, swap = SwapState(listOf(SwapOption.New)))
        val host = ComposeHost {
            // What goes away here is saved and brought back in the same way.
            val holder = rememberSaveableStateHolder()
            TestTheme { if (isThere) holder.SaveableStateProvider("page") { Content(state) } }
        }
        fun endAndReturn() = listOf(false, true).forEach {
            isThere = it
            host.idle()
        }

        host.click(host.icon())
        endAndReturn()
        assertTrue("behind the camera app", "Colour" in host.texts())

        host.click("Done")
        host.entries()
        host.click("Swap vehicle")
        assertTrue("New vehicle" in host.texts())
        endAndReturn()
        assertFalse("New vehicle" in host.texts())
    }

    @Test
    fun theWholePencilIsPartOfTheButton() {
        val host = ComposeHost { TestTheme { Content(ParkingUiState(car, looks = looks, ring = testRingRules)) } }
        val corner = checkNotNull(host.icon()).boundsInWindow.bottomRight

        host.touch(MotionEvent.ACTION_DOWN, corner.x - 6, corner.y - 6)
        host.touch(MotionEvent.ACTION_UP, corner.x - 6, corner.y - 6)

        assertTrue("Colour" in host.texts())
    }

    @Test
    fun onlyAPinHasANameAndAPinToChoose() {
        val mark = car.copy(source = ParkingSource.Mark(1), transport = null)

        assertEquals(null, ComposeHost { TestTheme { Content(ParkingUiState(mark, looks = looks, ring = testRingRules)) } }.icon())
    }

    @Test
    fun theHistorySaysWhatStandsWhereNow() {
        val tracked = car.copy(vehicle = Vehicle(1, Transport.VEHICLE, 0, "Red car", color = "red"))
        val left = car.copy(source = ParkingSource.Pin(2), timeMillis = parkedAt - 86_400_000, leftMillis = parkedAt - 80_000_000)
        val texts = textsOf("history") { HistoryContent(HistoryUiState(listOf(tracked, left), setOf(car.source), looks, showsGuesses = true), onParking = {}, onShowGuesses = {}) }

        assertEquals("Guesses", texts[0])
        assertEquals("Red car · still parked", texts[2])
        assertTrue(texts[4], texts[4].startsWith("Car? · left "))
    }
}
