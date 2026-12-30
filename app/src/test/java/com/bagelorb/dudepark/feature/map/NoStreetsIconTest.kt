package com.bagelorb.dudepark.feature.map

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.FakeLocationSource
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.TestTheme
import com.bagelorb.dudepark.core.testing.shoot
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.feature.map.parkings.MyLocationButton
import com.bagelorb.dudepark.feature.map.parkings.MyLocationViewModel
import com.bagelorb.dudepark.feature.map.parkings.ParkingMapState
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The sign that the streets are missing, in the corner of a map with the my-location button, in the colour of the empty basemap. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w200dp-h200dp-xhdpi")
@Category(TestKind.Screen::class)
class NoStreetsIconTest {
    private var basemap by mutableStateOf<Basemap.Shown?>(null)
    private val myLocation = MyLocationViewModel(FakeLocationSource(), flowOf(null), testSettingsRepository())

    private fun ComposeHost.hasIcon() =
        nodes().any { "The streets are missing" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }

    @Test
    fun itIsThereWhileTheStreetsAreMissing() {
        val host = ComposeHost {
            TestTheme {
                Box(Modifier.fillMaxSize().background(Color(0xFFF8F4F0))) {
                    NoStreetsIcon(basemap, Modifier.align(Alignment.BottomEnd))
                    MyLocationButton(myLocation, ParkingMapState(), Modifier.align(Alignment.BottomEnd).padding(8.dp))
                }
            }
        }
        assertFalse("still loading", host.hasIcon())

        basemap = Basemap.Shown.EMPTY
        host.idle()
        assertTrue(host.hasIcon())
        host.shoot("map-no-streets")

        basemap = Basemap.Shown.STREETS
        host.idle()
        assertFalse(host.hasIcon())
    }
}
