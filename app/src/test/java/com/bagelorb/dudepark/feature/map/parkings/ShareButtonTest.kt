package com.bagelorb.dudepark.feature.map.parkings

import android.app.Application
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.TestTheme
import com.bagelorb.dudepark.core.testing.render
import com.bagelorb.dudepark.domain.parkings.CurrentParkings
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.pins.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

/** Where Home has the button to share a parking, and what a press on it opens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Category(TestKind.Screen::class)
class ShareButtonTest {
    private val redCar = Vehicle(1, Transport.VEHICLE, 0, "Red car")
    private val car = Parking(ParkingSource.Pin(1), 0, Place(52.0, 5.0), Transport.VEHICLE, vehicle = redCar)
    private var state by mutableStateOf(HomeUiState(CurrentParkings(listOf(car)), looks = emptyMap(), ring = testRingRules, shown = car))

    private fun host() = ComposeHost { TestTheme { HomeAnswer(state, HomeSheetActions({}, {}, {}, {}, {}, {}, {}, null), vehicle = null) } }

    private fun ComposeHost.find(label: String): SemanticsNode? = nodes().firstOrNull { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } ||
            label in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
    }

    private fun ComposeHost.boundsOf(label: String) = checkNotNull(find(label)).boundsInWindow

    @Test
    fun theRaisedSheetHasItNextToNavigateWhichStaysWhereItIs() {
        val host = host()
        render(host.view)
        assertNull("in the way of finding it", host.find("Share"))
        val low = host.boundsOf("Navigate")

        state = state.copy(mode = HomeMode.DETAILS)
        host.idle()
        render(host.view)

        assertNotNull(host.find("Share"))
        assertEquals("on its line", low.center.y, host.boundsOf("Share").center.y, 1f)
        assertEquals(low, host.boundsOf("Navigate"))
    }

    @Test
    fun aPressLetsOneChooseTheAppToSendItWith() {
        state = state.copy(mode = HomeMode.DETAILS)
        val icon = checkNotNull(host().find("Share"))

        val button = generateSequence(icon) { it.parent }.first { it.config.contains(SemanticsActions.OnClick) }
        checkNotNull(button.config[SemanticsActions.OnClick].action).invoke()

        val chooser = shadowOf(ApplicationProvider.getApplicationContext<Application>()).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val sent = checkNotNull(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java))
        assertEquals("Red car\nhttps://www.google.com/maps/search/?api=1&query=52%2C5", sent.getStringExtra(Intent.EXTRA_TEXT))
    }
}
