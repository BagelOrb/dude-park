package com.bagelorb.dudepark.feature.map.spots

import android.annotation.SuppressLint
import android.os.SystemClock
import android.view.MotionEvent
import android.view.MotionEvent.ACTION_DOWN
import android.view.MotionEvent.ACTION_MOVE
import android.view.MotionEvent.ACTION_UP
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.viewinterop.AndroidView
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
import com.bagelorb.dudepark.feature.map.CameraMove
import com.bagelorb.dudepark.feature.map.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The accuracy ring over a view that stands for the map, which is a tenth of a metre a pixel: 10 m is a ring of 100 pixels. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h800dp-mdpi")
@Category(TestKind.Screen::class)
class AccuracyRingTest {
    private class FakeCamera : SpotCamera {
        val zooms = mutableListOf<String>()

        override fun centre() = GeoPoint(52.0, 5.0)

        override fun execute(move: CameraMove) = Unit

        override fun settle() = Unit

        override fun zoomTo(meters: Double) {
            zooms += "to $meters"
        }

        override fun zoomBy(factor: Float) {
            zooms += "by $factor"
        }
    }

    private val camera = FakeCamera()
    private val map = SpotMapState().also {
        it.driver = camera
        it.metersPerPx = 0.1
    }
    private val ring = RingOnMap(map, 10f, testRingRules)
    private val mapTouches = mutableListOf<Int>()

    @SuppressLint("ClickableViewAccessibility")
    private val host = ComposeHost {
        MaterialTheme {
            Box(Modifier.fillMaxSize()) {
                AndroidView(
                    { context ->
                        View(context).apply {
                            setOnTouchListener { _, event ->
                                mapTouches += event.actionMasked
                                true
                            }
                        }
                    },
                    Modifier.fillMaxSize().dragsRing(ring),
                )
                AccuracyRing(ring)
            }
        }
    }

    private val bounds = host.nodes().first().boundsInWindow

    /** A finger at [right] pixels beside the middle of the map. */
    private fun touch(action: Int, right: Float) = host.touch(action, bounds.center.x + right, bounds.center.y)

    private val texts get() = host.nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }

    @Test
    fun draggingTheRingOutMakesThePlaceLessAccurateAndLettingGoShowsFourTimesThat() {
        assertEquals(listOf("±10 m"), texts)

        touch(ACTION_DOWN, 110f)
        touch(ACTION_MOVE, 160f)
        assertEquals("not while it is dragged", emptyList<String>(), camera.zooms)
        assertEquals(listOf("±15 m"), texts)
        touch(ACTION_UP, 160f)

        assertEquals(listOf("to 60.0"), camera.zooms)
        assertEquals(Place(52.0, 5.0, 15f), ring.place())
        assertEquals("the map doesn't move with it", emptyList<Int>(), mapTouches)
    }

    @Test
    fun draggedToTheMiddleItStaysAsSmallAsItCanBe() {
        touch(ACTION_DOWN, -100f)
        touch(ACTION_MOVE, 0f)
        touch(ACTION_UP, 0f)

        assertEquals(1f, ring.meters)
    }

    @Test
    fun touchesAwayFromTheRingAreTheMaps() {
        for (right in listOf(0f, 160f)) {
            touch(ACTION_DOWN, right)
            touch(ACTION_MOVE, right + 30f)
            touch(ACTION_UP, right + 30f)
        }

        assertEquals(listOf(ACTION_DOWN, ACTION_MOVE, ACTION_UP, ACTION_DOWN, ACTION_MOVE, ACTION_UP), mapTouches)
        assertEquals(10f, ring.meters)
    }

    @Test
    fun aTapOnTheRingChangesNothing() {
        touch(ACTION_DOWN, 110f)
        touch(ACTION_UP, 110f)

        assertEquals(10f to emptyList<String>(), ring.meters to camera.zooms)
    }

    @Test
    fun aPinchThatBeginsOnTheRingZoomsAndLeavesTheRing() {
        val downAt = SystemClock.uptimeMillis()
        fun touch(action: Int, vararg rights: Float) {
            val fingers = Array(rights.size) { index -> MotionEvent.PointerProperties().also { it.id = index } }
            val places = Array(rights.size) { index ->
                MotionEvent.PointerCoords().also {
                    it.x = bounds.center.x + rights[index]
                    it.y = bounds.center.y
                }
            }
            val event = MotionEvent.obtain(downAt, downAt + 16, action, rights.size, fingers, places, 0, 0, 1f, 1f, 0, 0, 0, 0)
            host.view.dispatchTouchEvent(event)
            host.idle()
        }
        val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        touch(ACTION_DOWN, 100f)
        touch(ACTION_MOVE, 120f)
        touch(MotionEvent.ACTION_POINTER_DOWN or second, 100f, -100f)
        touch(ACTION_MOVE, 150f, -150f)
        touch(MotionEvent.ACTION_POINTER_UP or second, 150f, -150f)
        touch(ACTION_UP, 150f)

        assertEquals(10f to listOf("by 1.5"), ring.meters to camera.zooms)
    }

    @Test
    fun aSmallRingLeavesTheMiddleToTheMap() {
        assertFalse(isOnRing(distance = 5f, radius = 14f, reach = 24f))
        assertTrue(isOnRing(distance = 30f, radius = 14f, reach = 24f))
    }

    @Test
    fun theRingStartsAtWhatTheUserSaidBeforeAndNotAtWhatATripTold() {
        val told = ParkingSpot(SpotSource.Pin(1), 0, Place(52.0, 5.0, 30f), Transport.VEHICLE)

        assertEquals(10f, testRingRules.startOf(told))
        assertEquals(30f, testRingRules.startOf(told.copy(isByHand = true)))
        assertEquals("it stands somewhere else now", 10f, testRingRules.startOf(told.copy(isByHand = true, leftMillis = 9)))
        assertEquals(10f, testRingRules.startOf(null))
    }
}
