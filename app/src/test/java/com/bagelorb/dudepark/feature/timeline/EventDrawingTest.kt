package com.bagelorb.dudepark.feature.timeline

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.render
import com.bagelorb.dudepark.core.ui.ActivityColors
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** What the Canvas draws right of the gutter, at one pixel per dp. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Category(TestKind.Screen::class)
class EventDrawingTest {
    private val minute = 60_000L
    private val start = 1_000 * 3_600_000L

    /** The hour on screen: minute 0 at the top. */
    private fun at(minutes: Int) = start + minutes * minute

    private val vehicle = ActivityColors.fill(ActivityClass.VEHICLE, dark = false)
    private val still = ActivityColors.fill(ActivityClass.STILL, dark = false)

    @Test
    fun aPeriodIsABlockAcrossTheScreenWithTheEarliestAtTheTopAndUntrackedTimeIsEmpty() {
        val drawn = draw(ActivityPeriod(at(5), at(20), ActivityClass.VEHICLE), ActivityPeriod(at(40), at(55), ActivityClass.STILL))

        // At minutes 18, 30 and 48; left of the middle and near the right edge.
        val colours = listOf(0.3f, 0.5f, 0.8f).map { y -> listOf(0.4f, 0.9f).map { x -> drawn.pixel(x, y) } }

        assertEquals(listOf(listOf(vehicle, vehicle), listOf(drawn.background, drawn.background), listOf(still, still)), colours)
    }

    @Test
    fun theClassIsWrittenInItsBlockButNotInOneTooLowForIt() {
        // Half an hour is half the screen; ten seconds is a pixel or two.
        assertTrue(textIn(ActivityPeriod(at(0), at(30), ActivityClass.VEHICLE)))
        assertFalse(textIn(ActivityPeriod(at(0), at(0) + 10_000, ActivityClass.VEHICLE)))
    }

    /** Whether there is anything black in the block's top left part, where the text of a high enough block starts. */
    private fun textIn(period: ActivityPeriod): Boolean {
        val drawn = draw(period)
        return (0..400).any { x -> (0..100).any { y -> drawn.pixel(0.15f + x / 2000f, y / 1000f) == ActivityColors.ON_FILL } }
    }

    @Test
    fun aLineAcrossTheEventsMarksNow() {
        val drawn = draw(ActivityPeriod(at(5), at(55), ActivityClass.VEHICLE), nowMillis = at(30))

        val colours = listOf(0.4f, 0.9f).map { drawn.pixel(it, 0.5f) }

        assertEquals(List(2) { lightColorScheme().error.toArgb() }, colours)
    }

    @Test
    fun everyHourHasALineAcrossTheScreen() {
        val drawn = draw(viewport = TimelineViewport(start - 30 * minute, 60 * minute))

        // Drawn half on the next pixel, so not in its exact colour.
        val hasLine = listOf(0.4f, 0.9f).map { drawn.pixel(it, 0.5f) != drawn.background }

        assertEquals(listOf(true, true), hasLine)
    }

    private class Drawn(val pixels: Bitmap, val pixel: (x: Float, y: Float) -> Int) {
        /** Between the hour's lines, where nothing is recorded. */
        val background get() = pixel(0.5f, 0.6f)
    }

    private fun draw(vararg periods: ActivityPeriod, nowMillis: Long = at(90), viewport: TimelineViewport = TimelineViewport(start, 60 * minute)): Drawn {
        val data = TimelineData(emptyList(), emptyList(), oldestMillis = at(0), periods = periods.toList())
        val state = TimelineUiState(TimeFilter.All, data, viewport, nowMillis, activityPermissionGranted = true)
        val host = ComposeHost {
            MaterialTheme { TimelineCanvas(state, data, dark = false, actions = CanvasActions({}, { _, _ -> }, { _, _, _ -> }, {}, {}, { _, _ -> })) }
        }
        val bounds = host.nodes().single { it.config.getOrNull(SemanticsProperties.ContentDescription) != null }.boundsInWindow
        val pixels = render(host.view)
        return Drawn(pixels) { x, y ->
            pixels.getPixel((bounds.left + x * bounds.width).roundToInt(), (bounds.top + y * bounds.height).roundToInt())
        }
    }
}
