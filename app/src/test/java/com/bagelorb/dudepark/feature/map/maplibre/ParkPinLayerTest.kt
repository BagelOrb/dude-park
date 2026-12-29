package com.bagelorb.dudepark.feature.map.maplibre

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import android.graphics.RectF
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Picture
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.ui.PinColor
import com.bagelorb.dudepark.core.ui.PinIcon
import com.bagelorb.dudepark.core.ui.PinLook
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What the map gets for the park pins: a feature that names its image, and the images, drawn for real. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "xxhdpi")
@Category(TestKind.Android::class)
class ParkPinLayerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val van = PinLook(PinIcon.VAN, PinColor.RED)
    private val bicycle = PinLook(PinIcon.BICYCLE, PinColor.GREEN)

    private fun Bitmap.count(color: Int): Int {
        val pixels = IntArray(width * height)
        getPixels(pixels, 0, width, 0, 0, width, height)
        return pixels.count { it == color }
    }

    @Test
    fun eachPinIsAtItsPlaceWithItsIdAndTheImageOfItsTransport() {
        val pins = listOf(ParkPin(3, 0, 52.5, 4.5, Transport.VEHICLE, 0), ParkPin(4, 0, 52.6, 4.6, Transport.BICYCLE, 0))
        val features = ParkPinLayer.features(pins, mapOf(Transport.VEHICLE to van, Transport.BICYCLE to bicycle)).features().orEmpty()

        assertEquals(listOf(Point.fromLngLat(4.5, 52.5), Point.fromLngLat(4.6, 52.6)), features.map { it.geometry() })
        assertEquals(listOf(3, 4), features.map { it.getNumberProperty(ParkPinLayer.ID_PROPERTY).toInt() })
        assertEquals(listOf(van, bicycle).map { ParkPinLayer.imageName(it.copy(isGuess = true)) }, features.map { it.getStringProperty(ParkPinLayer.IMAGE_PROPERTY) })
    }

    private fun picture(color: Int) = ByteArrayOutputStream().let { bytes ->
        Bitmap.createBitmap(60, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }.compress(Bitmap.CompressFormat.PNG, 100, bytes)
        Picture(bytes.toByteArray())
    }

    @Test
    fun aPinOfAVehicleLooksAsWasChosenForIt() {
        val yellow = picture(Color.YELLOW)
        val vehicle = Vehicle(1, Transport.VEHICLE, 0, color = "purple", icon = "of a newer app", picture = yellow)
        val feature = ParkPinLayer.features(listOf(ParkPin(3, 0, 52.5, 4.5, Transport.VEHICLE, 0, vehicle = vehicle)), mapOf(Transport.VEHICLE to van)).features()!!.single()

        val look = PinLook(PinIcon.VAN, PinColor.PURPLE, yellow)
        assertEquals(ParkPinLayer.imageName(look), feature.getStringProperty(ParkPinLayer.IMAGE_PROPERTY))
        assertNotEquals(ParkPinLayer.imageName(look), ParkPinLayer.imageName(look.copy(picture = picture(Color.CYAN))))
    }

    @Test
    fun aPictureFillsTheHeadOfThePinWithinItsColour() {
        val image = ParkPinLayer.image(context, van.copy(picture = picture(Color.YELLOW)))

        assertEquals(Color.YELLOW, image.getPixel(image.width / 2, image.width / 2))
        assertTrue(image.count(Color.YELLOW) > image.width * image.height / 4)
        assertTrue(image.count(PinColor.RED.argb) > image.width * image.height / 20)
    }

    @Test
    fun aPictureThatCannotBeReadLeavesTheLogo() {
        val image = ParkPinLayer.image(context, van.copy(picture = Picture(byteArrayOf(1, 2))))

        assertTrue(image.sameAs(ParkPinLayer.image(context, van)))
    }

    @Test
    fun everyLookHasItsOwnImageName() {
        val names = PinIcon.entries.flatMap { icon -> PinColor.entries.map { ParkPinLayer.imageName(PinLook(icon, it)) } }

        assertEquals(names.size, names.distinct().size)
    }

    @Test
    fun everyLogoIsDrawnInWhiteOnTheChosenColour() {
        val images = PinIcon.entries.map { ParkPinLayer.image(context, PinLook(it, PinColor.RED)) }

        images.zip(PinIcon.entries).forEach { (image, icon) ->
            assertTrue("$icon", image.count(PinColor.RED.argb) > image.width * image.height / 5)
            // Inside the coloured drop, so apart from the white edge around it.
            val inner = Bitmap.createBitmap(image, image.width / 5, image.width / 5, image.width * 3 / 5, image.width * 3 / 5)
            assertTrue("$icon", inner.count(Color.WHITE) > inner.width * inner.height / 12)
        }
        assertEquals("no two logos are the same", images.size, images.map { image -> image.count(Color.WHITE) to image.count(PinColor.RED.argb) }.distinct().size)
    }

    /** Kept when `DUDEPARK_SHOTS` names a folder, to look at. */
    private fun shoot(name: String, image: Bitmap) {
        val folder = System.getenv("DUDEPARK_SHOTS") ?: return
        java.io.File(folder, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun aGuessIsSeeThroughWithADashedOutline() {
        val image = ParkPinLayer.image(context, van.copy(isGuess = true))
        val sure = ParkPinLayer.image(context, van)
        shoot("pin-guess", image)
        shoot("pin-sure", sure)
        shoot("pin-number", ParkPinLayer.numberImage(context, 3, PinColor.GREY.argb))

        // Beside the logo, within the head.
        val inside = Color.alpha(image.getPixel(image.width / 2, image.width / 6))
        assertTrue("$inside", inside in 1..200)
        assertEquals(255, Color.alpha(sure.getPixel(sure.width / 2, sure.width / 6)))
        val outline = (0 until image.width).map { image.getPixel(it, image.width / 2) }
        assertTrue("a logo in the colour", outline.any { it == PinColor.RED.argb })
        val dashes = (0 until 360 step 2).map { degrees ->
            val radius = image.width / 2 - image.width * 2f / 34
            val at = Math.toRadians(degrees.toDouble())
            image.getPixel((image.width / 2 + radius * Math.cos(at)).toInt(), (image.width / 2 + radius * Math.sin(at)).toInt())
        }.filterIndexed { i, _ -> i !in 30..60 } // where the tip is
        assertTrue(dashes.any { Color.alpha(it) == 255 } && dashes.any { Color.alpha(it) < 200 })
    }

    /** Of the pin that stands on (100, 100), at one pixel per dp. */
    private fun isHitAt(x: Float, y: Float) =
        RectF.intersects(pinTouchArea(PointF(x, y), radiusPx = 24f), RectF(83f, 56f, 117f, 100f))

    @Test
    fun aPinIsHitOnAndBesideItButNotUnderItsTip() {
        assertTrue(isHitAt(100f, 80f) && isHitAt(77f, 80f) && isHitAt(123f, 80f) && isHitAt(100f, 50f))
        assertTrue(!isHitAt(100f, 101f) && !isHitAt(70f, 80f) && !isHitAt(100f, 45f))
    }

    @Test
    fun theTipOfThePinIsTheMiddleOfItsBottomEdge() {
        val image = ParkPinLayer.image(context, van)
        val bottom = image.height - 3

        assertTrue(Color.alpha(image.getPixel(image.width / 2, bottom)) > 0)
        assertEquals(0, Color.alpha(image.getPixel(image.width / 4, bottom)))
    }

    @Test
    fun theCircleOfAPinIsWhereItWasPutAndThatOfOneWithoutAnAccuracyIsTheUnknownOne() {
        val pin = ParkPin(3, 0, 52.5, 4.5, Transport.VEHICLE, 0, accuracyMeters = 50f)
        val pins = listOf(pin.copy(movedTo = LatLon(52.0, 5.0, 111.195f)), pin.copy(accuracyMeters = null))

        val north = ParkPinLayer.circles(pins, 222.39f).features()!!.map { circle ->
            (circle.geometry() as Polygon).coordinates().single().maxOf { it.latitude() }
        }

        assertEquals(52.001, north[0], 1e-6)
        assertEquals(52.502, north[1], 1e-6)
    }
}
