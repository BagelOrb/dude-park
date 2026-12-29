package com.bagelorb.dudepark.feature.timeline

import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** A real finger drag on the agenda: the drawn content moves the way the finger does, like any list. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Screen::class)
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
        val start = TimelineViewport(now - 7 * hour, 2 * hour)
        var viewport = start
        var height = 0f
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            TimelineCanvas(
                state = TimelineUiState(TimeFilter.All, data(), start, nowMillis = now, activityPermissionGranted = true),
                data = data(),
                dark = false,
                actions = CanvasActions(
                    onGesture = {},
                    onScroll = { dy, heightPx ->
                        height = heightPx
                        viewport = viewport.scrolledBy(dy, heightPx, TimelineDays(now - 20 * hour, now - 10 * hour, now + 14 * hour))
                    },
                    onZoom = { _, _, _ -> },
                    onTap = {},
                    onCursor = {},
                    onRangeSelected = { _, _ -> },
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

    private fun data() = TimelineData(emptyList(), emptyList(), oldestMillis = now - 20 * hour)
}
