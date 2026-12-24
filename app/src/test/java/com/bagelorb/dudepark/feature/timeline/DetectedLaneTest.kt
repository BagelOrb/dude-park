package com.bagelorb.dudepark.feature.timeline

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.render
import com.bagelorb.dudepark.core.ui.ActivityColors
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Duration
import java.time.Instant
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** What the Canvas draws in the Detected lane, at one pixel per dp. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DetectedLaneTest {
    private val minute = 60_000L
    private val now = 1_000 * 3_600_000L

    /** The hour on screen: minute 0 at the bottom. */
    private fun at(minutes: Int) = now - (60 - minutes) * minute

    private val vehicle = ActivityColors.fill(ActivityClass.VEHICLE, dark = false)

    @Test
    fun aPeriodIsABandInItsClassColourAndUntrackedTimeStaysEmpty() {
        val lane = draw(
            periods = listOf(
                ActivityPeriod(at(5), at(15), ActivityClass.VEHICLE),
                ActivityPeriod(at(45), at(55), ActivityClass.VEHICLE),
            ),
        )

        // Four pixels beside the middle of the lane: the band is wider than a line.
        val pixels = listOf(10, 30, 50).map { lane.pixel(dx = 4, minute = it) }

        assertEquals(listOf(vehicle, lane.background, vehicle), pixels)
    }

    @Test
    fun aStopOnItsPeriodIsAWiderBlockInTheSameColourWithAnOutline() {
        val stop = TrackPoint.Stationary(52.0, 5.0, Instant.ofEpochMilli(at(20)), Instant.ofEpochMilli(at(40)), 20, 8f)
        val lane = draw(
            periods = listOf(ActivityPeriod(at(5), at(55), ActivityClass.VEHICLE)),
            marks = listOf(TrackMark(stop, at(20), at(40), ActivityClass.VEHICLE)),
        )

        // Inside the block beside the band, and on the block's left edge.
        val inside = lane.pixel(dx = -8, minute = 30)
        val edge = lane.pixel(dx = -10, minute = 30)

        assertEquals(listOf(true, false), listOf(inside, edge).map { it == vehicle })
        assertNotEquals(lane.background, edge)
    }

    private class Drawn(val pixels: Bitmap, val centreX: Int, val y: (minute: Int) -> Int) {
        fun pixel(dx: Int, minute: Int) = pixels.getPixel(centreX + dx, y(minute))

        /** The empty Activity lane to the left. */
        val background get() = pixel(dx = -40, minute = 30)
    }

    private fun draw(periods: List<ActivityPeriod> = emptyList(), marks: List<TrackMark> = emptyList()): Drawn {
        val viewport = TimelineViewport(now, 60 * minute)
        val data = TimelineData(
            emptyList(), marks, oldestMillis = at(0), estimateMaxAge = Duration.ofMinutes(10), periods = periods,
        )
        val state = TimelineUiState(TimeFilter.All, data, viewport, activityPermissionGranted = true)
        val host = ComposeHost {
            MaterialTheme { TimelineCanvas(state, data, dark = false, actions = CanvasActions({}, { _, _ -> }, { _, _, _ -> }, {}, {}, { _, _ -> })) }
        }
        val bounds = host.nodes().single { it.config.getOrNull(SemanticsProperties.ContentDescription) != null }.boundsInWindow
        val layout = timelineLayout(bounds.width, GUTTER_WIDTH.value, DETECTION_WIDTH.value, SPEED_WIDTH.value, LANE_GAP.value)
        val centreX = (bounds.left + layout.detection.startPx + layout.detection.widthPx / 2).roundToInt()
        return Drawn(render(host.view), centreX) { (bounds.top + viewport.yOf(at(it), bounds.height)).roundToInt() }
    }
}
