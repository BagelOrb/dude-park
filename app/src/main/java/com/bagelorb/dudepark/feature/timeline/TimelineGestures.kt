package com.bagelorb.dudepark.feature.timeline

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.TransformableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.gestures.transformable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.core.selection.Selection
import kotlin.math.abs

/** The latest of what the gestures read. Each is read when a gesture needs it, never while composing. */
internal class GestureSource(
    val state: () -> TimelineUiState,
    val data: () -> TimelineData,
    val actions: () -> CanvasActions,
    val layout: () -> TimelineLayout,
    /** The Canvas's height. */
    val heightPx: () -> Float,
    val onDrag: (DragState?) -> Unit,
)

/** The scroll and pinch states, and where the pinch's middle is reported. */
internal class CanvasMotion(val scroll: ScrollableState, val transform: TransformableState, val onFocalY: (Float) -> Unit)

@Composable
internal fun rememberCanvasMotion(source: GestureSource): CanvasMotion {
    var focalY by remember { mutableFloatStateOf(0f) }
    val scroll = rememberScrollableState { delta ->
        // The delta follows the finger (positive is down), so the content does too.
        source.actions().onScroll(delta, source.heightPx())
        delta
    }
    val transform = rememberTransformableState { zoomChange, _, _ -> source.actions().onZoom(zoomChange, focalY, source.heightPx()) }
    return CanvasMotion(scroll, transform) { focalY = it }
}

/**
 * All the gestures of the Canvas. Their order matters, and the keys of the pointer inputs must not change: a new key cancels
 * a gesture in progress.
 */
internal fun Modifier.timelineGestures(source: GestureSource, motion: CanvasMotion): Modifier = this
    .trackFingers(source, motion.onFocalY)
    .scrollable(motion.scroll, Orientation.Vertical)
    .transformable(motion.transform, canPan = { false })
    .tapGestures(source)
    // Last, so it gets the events first and can claim a drag before scrolling does.
    .pointerInput(Unit) {
        editGestures(source.layout, source.state, source.data, source.actions, source.onDrag)
    }

/** Remembers where the fingers are, so a pinch can zoom around them, and whether any is down, without consuming anything. */
private fun Modifier.trackFingers(source: GestureSource, onFocalY: (Float) -> Unit) = pointerInput(Unit) {
    awaitPointerEventScope {
        var down = false
        while (true) {
            val pressed = awaitPointerEvent(PointerEventPass.Initial).changes.filter { it.pressed }
            if (pressed.isNotEmpty()) onFocalY(pressed.map { it.position.y }.average().toFloat())
            if (down != pressed.isNotEmpty()) {
                down = pressed.isNotEmpty()
                source.actions().onGesture(down)
            }
        }
    }
}

private fun Modifier.tapGestures(source: GestureSource) = pointerInput(Unit) {
    detectTapGestures(
        onDoubleTap = { source.actions().onZoom(DOUBLE_TAP_ZOOM, it.y, source.heightPx()) },
        onTap = { tap ->
            val height = source.heightPx()
            val lanes = source.layout()
            val state = source.state()
            val label = if (tap.x in lanes.labels) {
                val time = state.viewport.timeAt(tap.y, height)
                state.labels.firstOrNull { time >= it.startMillis && time < it.endMillis }
            } else {
                null
            }
            val data = source.data()
            val hit = hitTest(tap.x, tap.y, TimelineGeometry(lanes, state.viewport, height), data.bars, data.marks, HIT_RADIUS.toPx())
            source.actions().onTap(hit, label)
        },
    )
}

/** The drags that change the selection, a label or the cursor. Scrolling and tapping get everything else. */
private suspend fun PointerInputScope.editGestures(
    layout: () -> TimelineLayout,
    state: () -> TimelineUiState,
    data: () -> TimelineData,
    actions: () -> CanvasActions,
    onDrag: (DragState?) -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    val height = size.height.toFloat()
    val timeAt = { y: Float -> state().viewport.timeAt(y, height) }
    if (down.position.x < layout().gutterPx) {
        down.consume()
        actions().onCursor(timeAt(down.position.y))
        follow(down) { actions().onCursor(timeAt(it.position.y)) }
        actions().onCursor(null)
        return@awaitEachGesture
    }
    val labels = state().labels
    val selection = state().selection
    val viewport = state().viewport
    val geometry = TimelineGeometry(layout(), viewport, height)
    val target = dragTargetAt(down.position.x, down.position.y, geometry, selection, labels, SNAP_REACH.toPx(), state().readOnly)
    val tolerance = reachMillis(SNAP_REACH.toPx(), viewport, height)
    // Built only once a drag or long press is claimed: most touches are scrolls and taps.
    val candidates by lazy(LazyThreadSafetyMode.NONE) { snapCandidates(data().snapTimes, labels, target) }

    fun dragAt(anchor: Long, y: Float): DragState {
        val snapped = snapTime(timeAt(y), candidates, tolerance)
        return DragState(target, anchor, target?.clamp(snapped) ?: snapped)
    }

    var latest: DragState
    if (target != null) {
        // Claim the drag early, before scrolling does, but leave a still finger to the tap.
        var moved: PointerInputChange? = null
        while (moved == null) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
            if (!change.pressed || change.isConsumed || event.changes.size > 1) return@awaitEachGesture
            if (abs(change.position.y - down.position.y) > viewConfiguration.touchSlop / 2) moved = change
        }
        latest = dragAt(timeAt(down.position.y), moved.position.y)
        moved.consume()
    } else {
        val pressed = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
        val anchor = snapTime(timeAt(pressed.position.y), candidates, tolerance)
        latest = DragState(null, anchor, anchor)
    }
    onDrag(latest)
    actions().onCursor(latest.timeMillis)
    val completed = follow(down) {
        latest = dragAt(latest.anchorMillis, it.position.y)
        onDrag(latest)
        actions().onCursor(latest.timeMillis)
    }
    onDrag(null)
    actions().onCursor(null)
    if (completed) commit(latest, selection, actions())
}

/** Consumes the pointer [down] until it lifts, reporting each move; false when a second finger ends it. */
private suspend fun AwaitPointerEventScope.follow(down: PointerInputChange, onMove: (PointerInputChange) -> Unit): Boolean {
    while (true) {
        val event = awaitPointerEvent()
        if (event.changes.count { it.pressed } > 1) return false
        val change = event.changes.firstOrNull { it.id == down.id } ?: return false
        change.consume()
        if (!change.pressed) return true
        onMove(change)
    }
}

private fun commit(drag: DragState, selection: Selection?, actions: CanvasActions) {
    when (val target = drag.target) {
        null, DragTarget.SelectionStart, DragTarget.SelectionEnd ->
            drag.selectionSpan(selection)?.takeIf { it.second > it.first }?.let { actions.onRangeSelected(it.first, it.second) }
        is DragTarget.LabelEdge -> actions.onResize(target.label, drag.startOf(target.label), drag.endOf(target.label))
        is DragTarget.Boundary -> actions.onMoveBoundary(target.before, target.after, drag.timeMillis)
    }
}

private const val DOUBLE_TAP_ZOOM = 2f
private val HIT_RADIUS = 24.dp
private val SNAP_REACH = 12.dp
