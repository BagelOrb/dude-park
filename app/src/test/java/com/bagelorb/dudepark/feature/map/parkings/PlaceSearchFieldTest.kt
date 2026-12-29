package com.bagelorb.dudepark.feature.map.parkings

import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import com.bagelorb.dudepark.core.location.PlaceAnswer
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.FakePlaceFinder
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.render
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.core.ui.DudeParkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/** The search field as one types in it, on a map that isn't loaded. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h100dp-xhdpi")
@Category(TestKind.Screen::class)
class PlaceSearchFieldTest {
    private val finder = FakePlaceFinder()
    private val viewModel = PlaceSearchViewModel(finder, testSettingsRepository())
    private val map = ParkingMapState()
    private var searches = 0

    private fun host() = ComposeHost { DudeParkTheme(darkTheme = false) { PlaceSearchField(viewModel, map, { searches++ }) } }

    private fun ComposeHost.field() = nodes().single { it.config.contains(SemanticsActions.SetText) }.config

    private fun ComposeHost.type(text: String) {
        field()[SemanticsActions.SetText].action!!.invoke(AnnotatedString(text))
        idle()
    }

    private fun ComposeHost.pressSearchKey() {
        field()[SemanticsActions.OnImeAction].action!!.invoke()
        idle()
    }

    private fun ComposeHost.press(label: String) {
        nodes().first { node ->
            node.config.contains(SemanticsActions.OnClick) &&
                node.children.any { label in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
        }.config[SemanticsActions.OnClick].action!!.invoke()
        idle()
    }

    /** Kept when `DUDEPARK_SHOTS` names a folder, to look at. */
    private fun ComposeHost.shoot(name: String) {
        val folder = System.getenv("DUDEPARK_SHOTS") ?: return
        java.io.File(folder, "$name.png").outputStream().use { render(view).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun theSearchKeyAndTheIconLookUpWhatWasTyped() {
        val host = host()
        host.shoot("place-search-empty")
        host.type("Dam 1")
        host.shoot("place-search-typed")

        host.pressSearchKey()
        host.shoot("place-search-searching")
        host.press("Search")

        assertEquals(listOf("Dam 1", "Dam 1"), finder.asked)
        assertEquals(2, searches)
    }

    @Test
    fun itSaysWhyThereIsNoPlace() {
        val host = host()
        host.type("Nowhere")

        host.pressSearchKey()
        finder.respond(PlaceAnswer.NotFound)
        host.idle()
        assertEquals("Place not found", ShadowToast.getTextOfLatestToast())

        host.pressSearchKey()
        finder.respond(PlaceAnswer.Unavailable)
        host.idle()
        assertEquals("Can't search now. Check your internet connection.", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun draggingTheMapEndsTheSearch() {
        val host = host()
        host.type("Dam 1")
        host.pressSearchKey()

        map.onPan()

        assertFalse(viewModel.uiState.value.isSearching)
    }

    @Test
    fun theCrossEmptiesIt() {
        val host = host()
        host.type("Dam 1")

        host.press("Clear")

        assertEquals("", viewModel.uiState.value.text)
    }
}
