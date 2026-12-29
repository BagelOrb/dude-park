package com.bagelorb.dudepark.feature.map.parkings

import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.GeoPoint
import org.junit.Assert.assertFalse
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
}
