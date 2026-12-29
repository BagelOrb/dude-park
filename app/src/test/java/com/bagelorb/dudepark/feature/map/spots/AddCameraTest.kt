package com.bagelorb.dudepark.feature.map.spots

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
    private var state by mutableStateOf(AddVehicleUiState(looks = emptyMap(), mapMeters = 1000))
    private val map = SpotMapState()

    private var me by mutableStateOf<GeoPoint?>(null)
    private var asked by mutableStateOf<GeoPoint?>(null)
    private var camera: CameraTarget? = null

    private fun host() = ComposeHost { camera = addCameraOf(state, me, asked, map) }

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

        state = state.copy(chosen = ParkingSpot(SpotSource.Pin(1), 0, Place(52.5, 5.5), Transport.VEHICLE))
        host.idle()
        state = state.copy(chosen = null)
        host.idle()

        assertEquals(around(better, 1000.0), camera)
    }
}
