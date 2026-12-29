package com.bagelorb.dudepark.feature.map.spots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import com.bagelorb.dudepark.core.location.PlaceAnswer
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Where the map of *Add vehicle* is sent, without the map: [SpotMapState.before] stands for where it is. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Screen::class)
class AddCameraTest {
    private val first = GeoPoint(52.0, 5.0)
    private val better = GeoPoint(52.0001, 5.0) // 11 m further
    private var state by mutableStateOf(AddVehicleUiState(looks = emptyMap(), ring = testRingRules, mapMeters = 1000))
    private val map = SpotMapState()

    private var me by mutableStateOf<GeoPoint?>(null)
    private var asked by mutableStateOf<GeoPoint?>(null)
    private var sought by mutableStateOf<PlaceAnswer.Found?>(null)
    private var camera: CameraTarget? = null

    private var isShown by mutableStateOf(true)

    private fun host() = ComposeHost {
        val saved = rememberSaveableStateHolder()
        if (isShown) saved.SaveableStateProvider("map") { Camera() }
    }

    @Composable
    private fun Camera() {
        camera = addCameraOf(state, me, asked, map, sought) {
            sought = null
            state = state.copy(chosen = null)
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
    private val chosenPlace = ParkingSpot(SpotSource.Pin(1), 0, Place(52.5, 5.5), Transport.VEHICLE)

    private fun ComposeHost.find(place: Place, isExact: Boolean) {
        sought = PlaceAnswer.Found(place, isExact)
        idle()
    }

    /** Also a little, as on a map that was zoomed in: *Add here* would be off by it. */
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

        assertEquals(CameraTarget.Single(GeoPoint(51.5, 4.5)), camera)
    }

    @Test
    fun aTownThatIsSoughtIsShownAsWideAsTheSettingAndAnAddressCloseUp() {
        me = first
        val host = host()

        host.find(town, isExact = false)
        assertEquals(around(GeoPoint(51.5, 4.5), 1000.0), camera)

        host.find(town, isExact = true)
        assertEquals(CameraTarget.Single(GeoPoint(51.5, 4.5)), camera)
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

        assertEquals(CameraTarget.Single(GeoPoint(51.5, 4.5)), camera)
    }

    @Test
    fun aSoughtPlaceTakesTheMapFromAChosenOneAndIsWhereToGoBackTo() {
        val host = host()
        asked = first
        host.idle()
        state = state.copy(chosen = chosenPlace)
        host.idle()

        host.find(town, isExact = true)
        assertEquals(CameraTarget.Single(GeoPoint(51.5, 4.5)), camera)

        state = state.copy(chosen = chosenPlace)
        host.idle()
        state = state.copy(chosen = null)
        host.idle()
        assertEquals(CameraTarget.Single(GeoPoint(51.5, 4.5)), camera)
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
    fun lettingGoOfAChosenPlaceGoesBackToWhereTheButtonFoundThePhone() {
        me = first
        val host = host()
        asked = better
        host.idle()

        state = state.copy(chosen = chosenPlace)
        host.idle()
        state = state.copy(chosen = null)
        host.idle()

        assertEquals(around(better, 1000.0), camera)
    }
}
