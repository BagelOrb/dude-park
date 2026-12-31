package com.bagelorb.dudepark.core.testing

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getAllSemanticsNodes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.launch
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/**
 * Shows a composable in a Robolectric activity, for reading its semantics and touching it; the test runner must be Robolectric. It makes
 * its own frames: Compose keeps the frame source of the first test in the process, which gives none in a later one.
 */
class ComposeHost(content: @Composable () -> Unit) {
    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()

    val view: View = activity.window.decorView

    private val frames = BroadcastFrameClock()
    private var frameNanos = 0L
    private val scope = CoroutineScope(Handler(Looper.getMainLooper()).asCoroutineDispatcher() + frames)
    private val recomposer = Recomposer(scope.coroutineContext)

    private var downAt = 0L
    private var time = 0L

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { recomposer.runRecomposeAndApplyChanges() }
        activity.setContent(recomposer, content)
        idle()
    }

    /** Lets the screen catch up with the state and finish its animations; one that never ends gets [MAX_FRAMES]. */
    fun idle() {
        val looper = shadowOf(Looper.getMainLooper())
        repeat(MAX_FRAMES) {
            looper.idle()
            Snapshot.sendApplyNotifications()
            looper.idle()
            if (!frames.hasAwaiters) return
            frameNanos += FRAME_NANOS
            frames.sendFrame(frameNanos)
            // As on a phone, where an animated scroll sees in each frame how far the last one got.
            composeRoots(view).forEach { it.measureAndLayoutForTest() }
        }
        looper.idle()
    }

    /**
     * Lets the screen catch up until [isShown], for what the app looks up on another thread first, such as in the database: [idle] only
     * knows about the main one. Gives up after [WAIT_MILLIS], for the test to say what is missing.
     */
    fun idleUntil(isShown: () -> Boolean) {
        val end = System.nanoTime() + WAIT_MILLIS * 1_000_000
        idle()
        while (!isShown() && System.nanoTime() < end) {
            Thread.sleep(10)
            idle()
        }
    }

    /** The system's back, which is for what is open on top. */
    fun back() {
        val top = windows().last()
        if (top == view) {
            activity.onBackPressedDispatcher.onBackPressed()
        } else {
            listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { top.dispatchKeyEvent(KeyEvent(it, KeyEvent.KEYCODE_BACK)) }
        }
        idle()
    }

    /** This window and what is open over it, such as a menu or a dialog, in that order. */
    fun windows(): List<View> = WindowInspector.getGlobalWindowViews().let { all -> all.drop(all.indexOf(view)) }

    /** The semantics nodes of all [windows]. */
    fun nodesOfAll(): List<SemanticsNode> = windows().flatMap { nodes(it) }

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

    private companion object {
        const val MAX_FRAMES = 200
        const val WAIT_MILLIS = 10_000L
        const val FRAME_NANOS = 16_000_000L
    }
}
