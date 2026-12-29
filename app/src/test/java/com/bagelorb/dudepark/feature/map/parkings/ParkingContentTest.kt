package com.bagelorb.dudepark.feature.map.parkings

import android.graphics.Bitmap
import android.view.MotionEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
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
import com.bagelorb.dudepark.core.testing.render
import com.bagelorb.dudepark.core.ui.DudeParkTheme
import com.bagelorb.dudepark.core.ui.PinColor
import com.bagelorb.dudepark.core.ui.PinIcon
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.core.vehicles.PinsUndo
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
        val host = ComposeHost { DudeParkTheme(darkTheme = false) { content() } }
        System.getenv("DUDEPARK_SHOTS")?.let { folder ->
            java.io.File(folder, "$name.png").outputStream().use { render(host.view).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return host.nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
    }

    private val vehicle = VehicleEdits(VehicleUiState("Volvo", PinLook(PinIcon.VAN, PinColor.RED)), {}, {}, {}, {}, {}, {}, PicturePicker({}, {}))

    @Composable
    private fun Content(state: ParkingUiState, details: DetailsUiState = DetailsUiState()) {
        val edits = ParkingEdits(SwapEdits({}, {}), DetailsEdits({}, {}, {}, {}, PicturePicker({}, {})), vehicle)
        ParkingContent(state, details, edits, TripOnMap(false) {})
    }

    private fun detailsOf(state: ParkingUiState) = textsOf("parking") { Content(state) }

    @Test
    fun onlyWhatIsStoredCanGetANoteAndAPhotoAndOnlyWhatIsThereCanBeMoved() {
        val offers = listOf("Change location", "Take photo")
        fun offered(parking: Parking): List<String> {
            val host = ComposeHost { DudeParkTheme(darkTheme = false) { Content(ParkingUiState(parking, looks = looks, ring = testRingRules)) } }
            assertTrue("an icon", offers.last() !in host.texts())
            return (host.texts() + host.descriptions()).filter { it in offers }
        }

        assertEquals(offers, offered(car))
        assertEquals(listOf("Take photo"), offered(car.copy(leftMillis = parkedAt + 1)))
        assertEquals(emptyList<String>(), offered(car.copy(source = ParkingSource.RideEnd(Transport.VEHICLE, parkedAt, car.place))))
    }

    @Test
    fun theNoteAndThePhotoAreUnderOneHeadingThatNamesThemBoth() {
        val jpeg = ByteArrayOutputStream().also { Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        val details = DetailsUiState(photo = Picture(jpeg.toByteArray()))
        val host = ComposeHost { DudeParkTheme(darkTheme = false) { Content(ParkingUiState(car, looks = looks, ring = testRingRules), details) } }
        fun top(label: String) = host.nodes().first { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } ||
                label in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }.positionInWindow.y

        val downwards = listOf("Parking situation", "Photo of the parking", "Take photo", "Note, such as the level or the row")

        assertEquals(downwards, downwards.sortedBy(::top))
    }

    @Test
    fun theDetailsNameTheVehicleAndTellItsLastTrip() {
        val volvo = car.copy(vehicle = Vehicle(1, Transport.VEHICLE, 0, name = "Volvo", color = "red"))
        val trip = LastTrip(parkedAt - 5_400_000, parkedAt, listOf(Place(52.0, 5.0), Place(52.1, 5.0)))

        val texts = detailsOf(ParkingUiState(volvo, TripSearch.Done(trip), looks = looks, ring = testRingRules))

        assertTrue(texts.containsAll(listOf("Volvo", "Last trip", "1 h 30 min · 11.1 km", "Show trip", "Change location")))
        assertFalse("a wrong parking is corrected, not removed", "Remove spot" in texts)
        assertTrue("Detection settings" !in texts)
        assertTrue("No trip to here was recorded." in detailsOf(ParkingUiState(volvo, TripSearch.Done(null), looks = looks, ring = testRingRules)))
        val mark = car.copy(source = ParkingSource.Mark(1), transport = null)
        assertTrue(detailsOf(ParkingUiState(mark, TripSearch.Done(null), looks = looks, ring = testRingRules)).none { it == "Last trip" })
    }

    @Test
    fun theTripOfAVehicleThatIsUnderWayIsTheCurrentOne() {
        val trip = LastTrip(parkedAt, parkedAt + 1_800_000, listOf(Place(52.0, 5.0), Place(52.1, 5.0)), isUnderWay = true)

        val texts = detailsOf(ParkingUiState(car.copy(leftMillis = parkedAt), TripSearch.Done(trip), looks = looks, ring = testRingRules))

        assertTrue(texts.containsAll(listOf("Current trip", "30 min · 11.1 km")))
        assertTrue("Last trip" !in texts)
    }

    @Test
    fun theNumberPlateIsReadWithoutOpeningTheEditor() {
        val volvo = car.copy(vehicle = Vehicle(1, Transport.VEHICLE, 0, name = "Volvo", plate = "AB-123-C"))

        assertTrue("AB-123-C" in detailsOf(ParkingUiState(volvo, looks = looks, ring = testRingRules)))
    }

    @Test
    fun aPinOffersToChangeItsVehicleAndListsTheOthers() {
        val fiat = ParkPin(2, parkedAt - 60_000, 52.001, 5.0, Transport.VEHICLE, 0, vehicle = Vehicle(2, Transport.VEHICLE, 0, "Fiat"))
        val van = SwapOption.Unparked(Vehicle(3, Transport.VEHICLE, 0, "Van", icon = "van", color = "purple"))
        val left = fiat.copy(id = 4, removal = PinRemoval(parkedAt, PinRemoval.By.TRIP), vehicle = null)
        val state = ParkingUiState(car, looks = looks, ring = testRingRules, swap = SwapState(listOf(SwapOption.Other(fiat), SwapOption.Other(left), van, SwapOption.New)))
        assertTrue("Change vehicle" in detailsOf(state))
        assertTrue("Change vehicle" !in detailsOf(ParkingUiState(car, looks = looks, ring = testRingRules)))

        val texts = textsOf("swap") { Column { SwapOptions(state, car) {} } }

        val names = listOf("Fiat", "Car", "Van", "New vehicle")
        assertEquals(names, texts.filter { it in names })
        assertTrue(texts[texts.indexOf("Fiat") + 1].endsWith("111 m from here"))
        assertTrue(texts[texts.indexOf("Car") + 1].startsWith("Under way since"))
        assertEquals("Cancel", texts.last())
    }

    private fun ComposeHost.icon() = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf("Edit vehicle") }

    private fun ComposeHost.descriptions() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }

    private fun ComposeHost.texts() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }

    private fun ComposeHost.click(node: SemanticsNode?) {
        checkNotNull(node?.config?.getOrNull(SemanticsActions.OnClick)?.action).invoke()
        idle()
    }

    private fun ComposeHost.click(text: String) = click(
        nodes().first { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.children.any { child -> child.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true }
        },
    )

    @Test
    fun theIconOpensTheNameLogoColourAndPictureRightThere() {
        val offers = listOf("Name", "Number plate", "Picture", "Logo", "Colour")
        val host = ComposeHost { DudeParkTheme(darkTheme = false) { Content(ParkingUiState(car, looks = looks, ring = testRingRules)) } }
        assertTrue(host.texts().none { it in offers })

        host.click(host.icon())
        System.getenv("DUDEPARK_SHOTS")?.let { folder ->
            java.io.File(folder, "vehicle.png").outputStream().use { render(host.view).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        assertTrue(host.texts().containsAll(offers + "Last trip"))
        assertTrue("icons", host.texts().none { "picture" in it })
        assertEquals(listOf("Choose picture", "Take picture"), host.descriptions().filter { "picture" in it })

        val closes = listOf<() -> Unit>({ host.click(host.icon()) }, { host.click("Done") }, { host.back() })
        for ((i, close) in closes.withIndex()) {
            close()
            assertTrue("$i", host.texts().none { it in offers })
            host.click(host.icon())
            assertTrue("$i", host.texts().containsAll(offers))
        }
    }

    @Test
    fun theWholePencilIsPartOfTheButtonWhichTellsWhetherItIsOpen() {
        val host = ComposeHost { DudeParkTheme(darkTheme = false) { Content(ParkingUiState(car, looks = looks, ring = testRingRules)) } }
        val corner = checkNotNull(host.icon()).boundsInWindow.bottomRight
        assertTrue(checkNotNull(host.icon()).config.contains(SemanticsActions.Expand))

        host.touch(MotionEvent.ACTION_DOWN, corner.x - 6, corner.y - 6)
        host.touch(MotionEvent.ACTION_UP, corner.x - 6, corner.y - 6)

        assertTrue("Colour" in host.texts())
        assertTrue(checkNotNull(host.icon()).config.contains(SemanticsActions.Collapse))
    }

    @Test
    fun undoingASwapClosesTheNameOfTheOneItWas() {
        val vehicle = Vehicle(1, Transport.VEHICLE, 0, "Volvo")
        val undo = PinsUndo(emptyList(), emptyList(), listOf(vehicle), emptySet())
        val host = ComposeHost { DudeParkTheme(darkTheme = false) { Content(ParkingUiState(car, looks = looks, ring = testRingRules, swap = SwapState(undo = undo))) } }
        host.click(host.icon())

        host.click("Undo")

        assertTrue("Colour" !in host.texts())
    }

    @Test
    fun aSwapClosesTheNameOfTheOneItWas() {
        val state = ParkingUiState(car, looks = looks, ring = testRingRules, swap = SwapState(listOf(SwapOption.New)))
        val host = ComposeHost { DudeParkTheme(darkTheme = false) { Content(state) } }
        host.click(host.icon())
        host.click("Change vehicle")
        assertTrue("Colour" in host.texts())

        host.click(host.nodes().last { node -> node.config.getOrNull(SemanticsActions.OnClick) != null && node.hasText("New vehicle") })

        assertTrue("Colour" !in host.texts())
    }

    private fun SemanticsNode.hasText(text: String): Boolean =
        config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true || children.any { it.hasText(text) }

    @Test
    fun onlyAPinHasANameAndAPinToChoose() {
        val mark = car.copy(source = ParkingSource.Mark(1), transport = null)

        assertEquals(null, ComposeHost { DudeParkTheme(darkTheme = false) { Content(ParkingUiState(mark, looks = looks, ring = testRingRules)) } }.icon())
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
