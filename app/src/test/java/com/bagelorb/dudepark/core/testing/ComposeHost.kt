package com.bagelorb.dudepark.core.testing

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getAllSemanticsNodes
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/** Shows a composable in a Robolectric activity, for reading its semantics and touching it; the test runner must be Robolectric. */
class ComposeHost(content: @Composable () -> Unit) {
    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()

    val view: View = activity.window.decorView

    private var downAt = 0L
    private var time = 0L

    init {
        activity.setContent(content = content)
        idle()
    }

    fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** The semantics nodes below [root], which is this window's view or a dialog's. */
    fun nodes(root: View = view): List<SemanticsNode> = composeRoots(root).flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false) }

    private fun composeRoots(view: View): List<RootForTest> = when {
        view is RootForTest -> listOf(view)
        view is ViewGroup -> (0 until view.childCount).flatMap { composeRoots(view.getChildAt(it)) }
        else -> emptyList()
    }

    /** One finger's [action] at ([x], [y]) in the window, a frame after the last one. */
    fun touch(action: Int, x: Float, y: Float) {
        if (action == MotionEvent.ACTION_DOWN) {
            downAt = SystemClock.uptimeMillis()
            time = downAt
        }
        time += 16
        val event = MotionEvent.obtain(downAt, time, action, x, y, 0)
        view.dispatchTouchEvent(event)
        event.recycle()
        idle()
    }
}
