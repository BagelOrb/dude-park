package com.bagelorb.dudepark.feature.map.parkings

import androidx.compose.runtime.saveable.SaverScope
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.feature.map.CameraMove
import com.bagelorb.dudepark.feature.map.CameraPlace
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.experimental.categories.Category

/** What a [ParkingMapState] asks of its map to have the detected places in view. */
@Category(TestKind.Logic::class)
class PlacesInViewTest {
    private class FakeCamera : ParkingCamera {
        override var place = CameraPlace(0.0, 0.0, 0.0, 0.0, 0.0)

        override fun restore(place: CameraPlace) {
            this.place = place
        }

        val zoomedOutTo = mutableListOf<Double>()

        override fun centre() = GeoPoint(52.0, 5.0)

        override fun execute(move: CameraMove) {
            place = CameraPlace(0.0, 0.0, 0.0, 0.0, 0.0)
        }

        var settled = 0

        override fun settle() {
            settled++
        }

        override fun zoomTo(meters: Double) = Unit

        override fun zoomOutTo(meters: Double) {
            zoomedOutTo += meters
        }

        override fun zoomBy(factor: Float) = Unit
    }

    private val camera = FakeCamera()
    private val map = ParkingMapState().also { it.driver = camera }
    private val near = GeoPoint(52.001, 5.0) // 111 m
    private val far = GeoPoint(51.9, 5.0) // 11.1 km

    @Test
    fun theFarthestPlaceDecidesHowFarTheMapZoomsOut() {
        map.bringInView(listOf(near, far))
        map.zoomOutToView()

        assertEquals("a fling is over first", 1, camera.settled)
        assertEquals(11_120.0, camera.zoomedOutTo.single(), 10.0)
    }

    @Test
    fun theMapGoesBackToWhereTheUserHadItOnlyWhenItIsAboutTheSame() {
        val overview = CameraTarget.Fit(51.0, 4.0, 52.0, 5.0)
        val trip = CameraTarget.Fit(51.0, 4.0, 51.1, 4.1)
        val byUser = CameraPlace(51.5, 4.5, 12.0, 0.0, 0.0)
        camera.place = byUser

        map.keepPlaceFor(overview)
        map.show(trip)
        assertNotEquals(byUser, camera.place)
        map.show(CameraTarget.Default)
        assertNotEquals("the list is about others by now", byUser, camera.place)
        map.show(overview)
        assertEquals(byUser, camera.place)

        map.show(overview)
        assertNotEquals("only once", byUser, camera.place)
    }

    @Test
    fun theWayBackOutlivesTheScreen() {
        val overview = CameraTarget.Fit(51.0, 4.0, 52.0, 5.0)
        val byUser = CameraPlace(51.5, 4.5, 12.0, 10.0, 0.0)
        camera.place = byUser
        map.keepPlaceFor(overview)
        map.show(CameraTarget.Default)

        val saved = with(ParkingMapState.Saver) { SaverScope { true }.save(map) }
        val anew = checkNotNull(ParkingMapState.Saver.restore(checkNotNull(saved)))
        anew.driver = camera
        assertEquals(GeoPoint(52.0, 5.0), anew.before)
        anew.show(overview)

        assertEquals(byUser, camera.place)
    }

    @Test
    fun whatAnEarlierVersionSavedDoesNoHarm() {
        assertEquals(null, checkNotNull(ParkingMapState.Saver.restore(listOf(52.0, 5.0))).before)
    }

    @Test
    fun withoutPlacesTheMapStaysAsItIs() {
        map.bringInView(emptyList<GeoPoint>())
        map.zoomOutToView()

        assertEquals(emptyList<Double>(), camera.zoomedOutTo)
    }

    @Test
    fun onceTheMapIsMovedAnotherSizeOfItNoLongerZoomsItOut() {
        val moves = listOf<ParkingMapState.() -> Unit>(
            { onMove() }, { onPan() }, { centreOn(near) }, { closeUpOn(near) }, { goBack() }, { goTo(near) },
        )
        moves.forEach { move ->
            map.bringInView(listOf(far))
            map.move()
            map.zoomOutToView()
        }

        assertEquals(emptyList<Double>(), camera.zoomedOutTo)
    }
}
