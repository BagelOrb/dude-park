package com.bagelorb.dudepark.feature.map.parkings

import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class ShownCameraTest {
    private fun camera(east: Double, follows: Any? = null, coveredPx: Float = 0f, returns: Int = 0) =
        ShownCamera(CameraTarget.Single(GeoPoint(52.0, east)), coveredPx, returns, follows)

    @Test
    fun theMapGoesToEveryNewCameraAndNotAgainToTheSame() {
        assertTrue(camera(5.0).isDueAfter(null, isMoved = true))
        assertTrue(camera(5.1).isDueAfter(camera(5.0), isMoved = true))
        assertFalse(camera(5.0).isDueAfter(camera(5.0), isMoved = true))
    }

    @Test
    fun whatIsFollowedMovesTheMapUntilTheUserDoes() {
        assertTrue(camera(5.1, "trip").isDueAfter(camera(5.0, "trip"), isMoved = false))
        assertFalse(camera(5.1, "trip").isDueAfter(camera(5.0, "trip"), isMoved = true))
        assertTrue("another trip", camera(5.1, "other").isDueAfter(camera(5.0, "trip"), isMoved = true))
        assertTrue("the sheet", camera(5.1, "trip", coveredPx = 9f).isDueAfter(camera(5.0, "trip"), isMoved = true))
        assertTrue("back", camera(5.1, "trip", returns = 1).isDueAfter(camera(5.0, "trip"), isMoved = true))
    }

    private val both = CameraTarget.Fit(52.0, 5.0, 52.1, 5.1)

    @Test
    fun withoutStreetsTheMapGoesToTheWiderCameraOnce() {
        val cameras = ShownCameras()

        assertEquals(both, cameras.next(camera(5.0), both, isMoved = false))
        assertNull("the phone went on", cameras.next(camera(5.0), CameraTarget.Fit(52.0, 5.0, 52.2, 5.2), isMoved = false))
        assertNull("the streets came", cameras.next(camera(5.0), null, isMoved = false))
        assertEquals("another vehicle", camera(5.1).target, cameras.next(camera(5.1), null, isMoved = true))
    }

    @Test
    fun aPhoneFoundLaterWidensTheCameraUnlessTheUserMovedTheMap() {
        val untouched = ShownCameras().apply { next(camera(5.0), null, isMoved = false) }
        assertEquals(both, untouched.next(camera(5.0), both, isMoved = false))

        val moved = ShownCameras().apply { next(camera(5.0), null, isMoved = false) }
        assertNull(moved.next(camera(5.0), both, isMoved = true))
    }

    @Test
    fun anotherVehicleWithoutStreetsIsAlsoShownWithThePhone() {
        val cameras = ShownCameras().apply { next(camera(5.0), both, isMoved = false) }
        val others = CameraTarget.Fit(52.0, 5.0, 52.3, 5.3)

        assertEquals(others, cameras.next(camera(5.1), others, isMoved = true))
    }
}
