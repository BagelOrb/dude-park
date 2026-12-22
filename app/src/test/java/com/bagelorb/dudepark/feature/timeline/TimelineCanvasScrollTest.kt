package com.bagelorb.dudepark.feature.timeline

import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.bagelorb.dudepark.core.settings.TimeFilter
import java.time.Duration
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** A real finger drag on the lanes: the drawn content moves the way the finger does, like any list. */
@RunWith(RobolectricTestRunner::class)
class TimelineCanvasScrollTest {
    private val hour = 3_600_000L
    private val now = 1_000 * hour
    private val time = now - 6 * hour

    @Test
    fun draggingTheFingerDownMovesTheContentDown() {
        val (before, after) = yBeforeAndAfterDrag(fromY = 100f, toY = 350f)

        assertTrue("y went from $before to $after", after > before)
    }

    @Test
    fun draggingTheFingerUpMovesTheContentUp() {
        val (before, after) = yBeforeAndAfterDrag(fromY = 350f, toY = 100f)

        assertTrue("y went from $before to $after", after < before)
    }

    /** Where [time] is drawn before and after a finger drags from [fromY] to [toY], right of the time gutter. */
    private fun yBeforeAndAfterDrag(fromY: Float, toY: Float): Pair<Float, Float> {
        val start = TimelineViewport(now - 5 * hour, 2 * hour)
        var viewport = start
        var height = 0f
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            TimelineCanvas(
                state = TimelineUiState(TimeFilter.All, data(), start, activityPermissionGranted = true),
                data = data(),
                dark = false,
                actions = CanvasActions(
                    onGesture = {},
                    onScroll = { dy, heightPx ->
                        height = heightPx
                        viewport = viewport.scrolledBy(dy, heightPx, oldestMillis = now - 20 * hour, nowMillis = now)
                    },
                    onZoom = { _, _, _ -> },
                    onTap = { _, _ -> },
                    onCursor = {},
                    onRangeSelected = { _, _ -> },
                    onResize = { _, _, _ -> },
                    onMoveBoundary = { _, _, _ -> },
                ),
            )
        }
        shadowOf(activity.mainLooper).idle()

        val view = activity.window.decorView
        val downAt = SystemClock.uptimeMillis()
        fun touch(action: Int, y: Float, afterMillis: Long) {
            val event = MotionEvent.obtain(downAt, downAt + afterMillis, action, 200f, y, 0)
            view.dispatchTouchEvent(event)
            event.recycle()
            shadowOf(activity.mainLooper).idle()
        }
        touch(MotionEvent.ACTION_DOWN, fromY, 0)
        (1..10).forEach { touch(MotionEvent.ACTION_MOVE, fromY + (toY - fromY) * it / 10, it * 16L) }
        touch(MotionEvent.ACTION_UP, toY, 176)

        assertTrue("the drag never scrolled", height > 0f)
        return start.yOf(time, height) to viewport.yOf(time, height)
    }

    private fun data() = TimelineData(emptyList(), emptyList(), oldestMillis = now - 20 * hour, estimateMaxAge = Duration.ofMinutes(10))
}
