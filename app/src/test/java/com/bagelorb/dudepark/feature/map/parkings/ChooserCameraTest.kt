package com.bagelorb.dudepark.feature.map.parkings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import com.bagelorb.dudepark.core.location.PlaceAnswer
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Where the map under a [LocationChooser] is sent, without the map: [ParkingMapState.before] stands for where it is. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Screen::class)
class ChooserCameraTest {
    private val first = GeoPoint(52.0, 5.0)
    private val better = GeoPoint(52.0001, 5.0) // 11 m further
    private val map = ParkingMapState()

    private var me by mutableStateOf<GeoPoint?>(null)
    private var asked by mutableStateOf<GeoPoint?>(null)
    private var sought by mutableStateOf<PlaceAnswer.Found?>(null)
    private var picked by mutableStateOf<GeoPoint?>(null)
    private var isCloseUp = false
    private var camera: CameraTarget? = null

    /** With the ring of 10 m in view. */
    private fun closeUp(point: GeoPoint) = CameraTarget.Single(point, minMeters = 40.0)

    private var isShown by mutableStateOf(true)

    private fun host() = ComposeHost {
        val saved = rememberSaveableStateHolder()
        if (isShown) saved.SaveableStateProvider("map") { Camera() }
    }

    @Composable
    private fun Camera() {
        camera = chooserCameraOf(ChooserBegin(me, isCloseUp, RingOnMap(map, testRingRules).beginMeters), ChooserAsks(picked, asked, sought), map, meters = 1000) {
            sought = null
            picked = null
        }
    }

    /** Makes the screen anew, with what it saved. */
    private fun ComposeHost.turn() {
        isShown = false
        idle()
        isShown = true
        idle()
    }

    private val town = Place(51.5, 4.5)
    private val detected = GeoPoint(52.5, 5.5)

    private fun ComposeHost.find(place: Place, isExact: Boolean) {
        sought = PlaceAnswer.Found(place, isExact)
        idle()
    }

    /** Also a little, as on a map that was zoomed in: the parking would be off by it. */
    @Test
    fun aBetterLocDoesNotMoveAMapThatTheUserDragged() {
        me = first
        val host = host()

        map.onPan()
        map.before = GeoPoint(52.00001, 5.0)
        me = better
        host.idle()
        assertEquals(around(first, 1000.0), camera)

        host.turn()
        assertEquals(around(GeoPoint(52.00001, 5.0), 1000.0), camera)
    }

    @Test
    fun aMapDraggedBeforeItHadAStartStillGoesToTheFirstLoc() {
        val host = host()
        map.onPan()

        me = first
        host.idle()

        assertEquals(around(first, 1000.0), camera)
    }

    @Test
    fun turningTheScreenKeepsASoughtAddressCloseUp() {
        val host = host()
        host.find(town, isExact = true)

        me = first
        host.turn()

        assertEquals(closeUp(GeoPoint(51.5, 4.5)), camera)
    }

    @Test
    fun aTownThatIsSoughtIsShownAsWideAsTheSettingAndAnAddressCloseUp() {
        me = first
        val host = host()

        host.find(town, isExact = false)
        assertEquals(around(GeoPoint(51.5, 4.5), 1000.0), camera)

        host.find(town, isExact = true)
        assertEquals(closeUp(GeoPoint(51.5, 4.5)), camera)
    }

    @Test
    fun seekingTheSamePlaceAgainGoesBackThere() {
        val host = host()
        host.find(town, isExact = true)
        val returns = map.returns

        host.find(town, isExact = true)

        assertEquals(returns + 1, map.returns)
    }

    @Test
    fun aLocThatComesAfterASoughtPlaceDoesNotMoveTheMap() {
        val host = host()
        host.find(town, isExact = true)

        me = first
        host.idle()

        assertEquals(closeUp(GeoPoint(51.5, 4.5)), camera)
    }

    @Test
    fun aSoughtPlaceLetsGoOfAPickedOne() {
        me = first
        val host = host()
        picked = detected
        host.idle()

        host.find(town, isExact = true)

        assertEquals(closeUp(GeoPoint(51.5, 4.5)), camera)
        assertEquals(null, picked)
    }

    @Test
    fun aPlacePickedOnAMapWithoutAStartIsWhereItBeginsAndLaterLocsLeaveThatAlone() {
        val host = host()
        picked = detected
        host.idle()
        me = first
        host.idle()

        assertEquals(around(detected, 1000.0), camera)
    }

    /** As when the location of what is parked is changed. */
    @Test
    fun itBeginsCloseUpAtWhatIsThereAndStaysWhereItWasDraggedWhenTheScreenTurns() {
        isCloseUp = true
        me = first
        val host = host()
        assertEquals(closeUp(first), camera)

        map.onPan()
        map.before = better
        host.turn()

        assertEquals(closeUp(better), camera)
    }

    @Test
    fun aBetterLocMovesAMapThatNobodyTouched() {
        me = first
        val host = host()
        map.before = first

        me = better
        host.idle()

        assertEquals(around(better, 1000.0), camera)
    }

    @Test
    fun afterTheButtonABetterLocNoLongerSetsTheZoom() {
        me = first
        val host = host()

        asked = first // the button puts the map back where it started
        map.before = first
        host.idle()
        me = better
        host.idle()

        assertEquals(around(first, 1000.0), camera)
    }

    @Test
    fun onlyTheFirstLocOfTheButtonShowsTheSurroundingsOfAMapWithoutAStart() {
        val host = host()
        assertEquals(null, camera)

        asked = first
        host.idle()
        assertEquals(around(first, 1000.0), camera)

        map.before = first
        asked = better
        host.idle()
        assertEquals(around(first, 1000.0), camera)
    }

    @Test
    fun draggingTheRingLeavesTheCameraButAnAddressSoughtAfterwardsHasAllOfItInView() {
        isCloseUp = true
        me = first
        val host = host()

        map.ringMeters = 200f
        host.idle()
        assertEquals(closeUp(first), camera)

        host.find(town, isExact = true)
        assertEquals(CameraTarget.Single(GeoPoint(51.5, 4.5), minMeters = 800.0), camera)
    }

    @Test
    fun aRingFromBeforeTheScreenTurnedIsInViewToo() {
        val turned = RingOnMap(ParkingMapState(before = first, ringMeters = 200f), testRingRules)
        assertEquals(800.0, turned.beginMeters, 0.0)
    }
}
