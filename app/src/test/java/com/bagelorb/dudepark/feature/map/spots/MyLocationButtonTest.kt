package com.bagelorb.dudepark.feature.map.spots

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.bagelorb.dudepark.core.location.LocResult
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.FakeLocationSource
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.render
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.core.ui.DudeParkTheme
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/** The my-location button as one sees and presses it, on a map that isn't loaded. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w100dp-h100dp-xhdpi")
@Category(TestKind.Screen::class)
class MyLocationButtonTest {
    private val source = FakeLocationSource()
    private val viewModel = MyLocationViewModel(source, flowOf(null), testSettingsRepository())
    private val map = SpotMapState()
    private var isShown by mutableStateOf(true)

    private fun host() = ComposeHost { DudeParkTheme(darkTheme = false) { if (isShown) MyLocationButton(viewModel, map) } }

    private fun ComposeHost.label() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }.single()

    private fun ComposeHost.press() {
        nodes().first { it.config.contains(SemanticsActions.OnClick) }.config[SemanticsActions.OnClick].action!!.invoke()
        idle()
    }

    /** Kept when `DUDEPARK_SHOTS` names a folder, to look at. */
    private fun ComposeHost.shoot(name: String) {
        val folder = System.getenv("DUDEPARK_SHOTS") ?: return
        java.io.File(folder, "$name.png").outputStream().use { render(view).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun itSaysThatItIsLookingAndWhyItFoundNothing() {
        val host = host()
        host.shoot("my-location")
        assertEquals("My location", host.label())

        host.press()
        host.shoot("my-location-searching")
        assertEquals("Looking for your location…", host.label())

        source.respond(LocResult.GpsOff)
        host.idle()
        assertEquals("My location", host.label())
        assertEquals("GPS is switched off. Turn on Location in quick settings.", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun draggingTheMapStopsTheSearch() {
        val host = host()
        host.press()
        assertTrue(viewModel.uiState.value.isSearching)

        map.onPan()

        assertFalse(viewModel.uiState.value.isSearching)
    }

    @Test
    fun leavingTheMapStopsTheSearch() {
        val host = host()
        host.press()
        assertTrue(viewModel.uiState.value.isSearching)

        isShown = false
        host.idle()

        assertFalse(viewModel.uiState.value.isSearching)
    }
}
