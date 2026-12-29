package com.bagelorb.dudepark.feature.map

import android.view.MotionEvent.ACTION_DOWN
import android.view.MotionEvent.ACTION_MOVE
import android.view.MotionEvent.ACTION_UP
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.testing.ComposeHost
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What a finger on the control bar's scrubber reports. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h800dp-mdpi")
@Category(TestKind.Screen::class)
class ScrubberGestureTest {
    private val calls = mutableListOf<String>()
    private var controls by mutableStateOf(MapControls(selection = rangeSelection(2_000, 8_000)))
    private var end by mutableLongStateOf(10_000)

    private val actions = ControlActions(
        onTogglePlay = {},
        onSpeed = {},
        onFollow = {},
        onNavigate = {},
        onPlayhead = { calls += "playhead $it" },
        onSelect = { selection: Selection -> calls += "select ${selection.startMillis}..${selection.endMillis}" },
    )

    private val host = ComposeHost {
        MaterialTheme { ControlBar(0, end, controls, tracking = false, timeText = Long::toString, actions) }
    }

    private val bounds: Rect = host.nodes()
        .single { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Time scrubber") == true }
        .boundsInWindow

    // The bar is 12 dp below the top, its ends 11 dp in from the sides.
    private val geometry = ScrubberGeometry(0, 10_000, bounds.width, insetPx = 11f)

    private fun touch(action: Int, millis: Long, belowTop: Float) = host.touch(action, bounds.left + geometry.x(millis), bounds.top + belowTop)

    @Test
    fun aboveTheBarTheDragMovesThePlayheadUntilTheFingerLifts() {
        touch(ACTION_DOWN, 5_000, 4f)
        touch(ACTION_MOVE, 10_000, 4f)
        touch(ACTION_UP, 10_000, 4f)

        assertEquals(listOf("playhead 5000", "playhead 10000"), calls)
    }

    @Test
    fun aHandleDragKeepsTheOtherHandleWhereItWasAtTheStartOfTheDrag() {
        touch(ACTION_DOWN, 2_000, 30f)
        controls = controls.copy(selection = rangeSelection(5_000, 6_000))
        host.idle()
        touch(ACTION_MOVE, 10_000, 30f)
        touch(ACTION_UP, 10_000, 30f)

        assertEquals(listOf("select 2000..8000", "select 8000..10000"), calls)
    }

    @Test
    fun theEndHandleDragKeepsTheStart() {
        touch(ACTION_DOWN, 8_000, 30f)
        touch(ACTION_MOVE, 0, 30f)
        touch(ACTION_UP, 0, 30f)

        assertEquals(listOf("select 2000..8000", "select 0..2000"), calls)
    }

    @Test
    fun aRangeThatGrowsDuringADragNeitherEndsItNorChangesItsScale() {
        touch(ACTION_DOWN, 5_000, 4f)
        end = 20_000
        host.idle()
        touch(ACTION_MOVE, 10_000, 4f)
        touch(ACTION_UP, 10_000, 4f)
        touch(ACTION_DOWN, 10_000, 4f)
        touch(ACTION_UP, 10_000, 4f)

        assertEquals(listOf("playhead 5000", "playhead 10000", "playhead 20000"), calls)
    }
}
