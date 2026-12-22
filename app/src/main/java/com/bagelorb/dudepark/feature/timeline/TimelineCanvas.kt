package com.bagelorb.dudepark.feature.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.labels.Selection
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.ui.ActivityClass
import com.bagelorb.dudepark.core.ui.ActivityColors
import com.bagelorb.dudepark.core.ui.formatNumber
import com.bagelorb.dudepark.core.ui.label
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.labels.Stretch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.abs
import kotlin.math.roundToInt

/** What happens on the Canvas, apart from drawing. */
class CanvasActions(
    /** The first finger went down (true) or the last one lifted. */
    val onGesture: (active: Boolean) -> Unit,
    val onScroll: (dyPx: Float, heightPx: Float) -> Unit,
    val onZoom: (factor: Float, focalY: Float, heightPx: Float) -> Unit,
    /** A tap right of the gutter; [label] is the label block tapped in the Labels lane, else [hit] is what was found. */
    val onTap: (hit: TimelineHit?, label: Label?) -> Unit,
    /** The finger in the gutter, or dragging a handle: the cursor is at [timeMillis]; null when it lifts. */
    val onCursor: (timeMillis: Long?) -> Unit,
    val onRangeSelected: (fromMillis: Long, toMillis: Long) -> Unit,
    val onResize: (label: Label, startMillis: Long, endMillis: Long) -> Unit,
    val onMoveBoundary: (before: Label, after: Label, atMillis: Long) -> Unit,
)

internal val GUTTER_WIDTH = 48.dp
internal val DETECTION_WIDTH = 24.dp
internal val SPEED_WIDTH = 56.dp
internal val LANE_GAP = 6.dp

internal fun Density.lanesFor(widthPx: Float) =
    timelineLayout(widthPx, GUTTER_WIDTH.toPx(), DETECTION_WIDTH.toPx(), SPEED_WIDTH.toPx(), LANE_GAP.toPx())

/**
 * The single Canvas: the time gutter and the lanes, drawn only for the visible span. `scrollable` moves it, `transformable` (pinch
 * only) zooms it around the fingers' middle, a double tap zooms in; a drag from the gutter scrubs the cursor, a drag from a handle or a
 * label edge moves it and a long press selects a range.
 */
@Composable
internal fun TimelineCanvas(
    state: TimelineUiState,
    data: TimelineData,
    dark: Boolean,
    actions: CanvasActions,
) {
    val viewport = state.viewport
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val colors = MaterialTheme.colorScheme
    var size by remember { mutableStateOf(IntSize.Zero) }
    var focalY by remember { mutableFloatStateOf(0f) }
    var drag by remember { mutableStateOf<DragState?>(null) }
    val current by rememberUpdatedState(state)
    val currentData by rememberUpdatedState(data)
    val currentActions by rememberUpdatedState(actions)
    val zone = state.zone
    val layout = with(density) { lanesFor(size.width.toFloat()) }
    val currentLayout by rememberUpdatedState(layout)

    val scrollState = rememberScrollableState { delta ->
        // The delta follows the finger (positive is down), so the content does too.
        currentActions.onScroll(delta, size.height.toFloat())
        delta
    }
    val transformState = rememberTransformableState { zoomChange, _, _ -> currentActions.onZoom(zoomChange, focalY, size.height.toFloat()) }

    val from = viewport.topMillis - viewport.spanMillis
    val timeFormat = remember(zone) { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(zone) }
    val dateFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    // The description only changes when the span's minutes or its class do, not on every scroll frame.
    val summary = timelineSummary(viewport, data, timeFormat)
    val texts = remember(measurer, colors, timeFormat, dateFormat) { TextCache(measurer, colors, timeFormat, dateFormat) }
    val classNames = ActivityClass.entries.associateWith { stringResource(it.label()) }
    val maxSpeedText = stringResource(R.string.timeline_speed_max, formatNumber((data.maxSpeed * KMH_PER_MPS).roundToInt().toDouble()))
    val strokes = remember(density) { with(density) { Strokes(Stroke(1.dp.toPx()), Stroke(2.dp.toPx()), Stroke(1.5.dp.toPx())) } }

    // Leaving the screen with a finger down ends the gesture too.
    DisposableEffect(Unit) { onDispose { currentActions.onGesture(false) } }

    Canvas(
        Modifier
            .fillMaxSize()
            // Bars and stops reach past the visible span; keep them off the headings and chips.
            .clipToBounds()
            .onSizeChanged { size = it }
            .semantics { contentDescription = summary }
            .pointerInput(Unit) {
                // Remember where the fingers are, so a pinch can zoom around them, and whether any is down, without consuming anything.
                awaitPointerEventScope {
                    var down = false
                    while (true) {
                        val pressed = awaitPointerEvent(PointerEventPass.Initial).changes.filter { it.pressed }
                        if (pressed.isNotEmpty()) focalY = pressed.map { it.position.y }.average().toFloat()
                        if (down != pressed.isNotEmpty()) {
                            down = pressed.isNotEmpty()
                            currentActions.onGesture(down)
                        }
                    }
                }
            }
            .scrollable(scrollState, Orientation.Vertical)
            .transformable(transformState, canPan = { false })
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { currentActions.onZoom(DOUBLE_TAP_ZOOM, it.y, size.height.toFloat()) },
                    onTap = { tap ->
                        val height = size.height.toFloat()
                        val lanes = currentLayout
                        val label = if (tap.x in lanes.labels) {
                            val time = current.viewport.timeAt(tap.y, height)
                            current.labels.firstOrNull { time >= it.startMillis && time < it.endMillis }
                        } else {
                            null
                        }
                        val hit = hitTest(
                            tap.x, tap.y, lanes, current.viewport, height,
                            currentData.bars, currentData.marks, HIT_RADIUS.toPx(),
                        )
                        currentActions.onTap(hit, label)
                    },
                )
            }
            // Last, so it gets the events first and can claim a drag before scrolling does.
            .pointerInput(Unit) {
                editGestures(
                    layout = { currentLayout },
                    state = { current },
                    data = { currentData },
                    actions = { currentActions },
                    onDrag = { drag = it },
                )
            },
    ) {
        val height = this.size.height
        val to = viewport.topMillis
        drawGutter(viewport, layout, zone, texts)
        data.gaps.visibleStretches(from, to).forEach { drawGap(it, viewport, layout, colors.outlineVariant) }
        val surface = Color(ActivityColors.surface(dark))
        data.bars.visibleIn(from, to).forEach { drawBar(it, viewport, layout, dark, surface, strokes) }
        data.moves.filter { it.endMillis >= from && it.startMillis <= to }.forEach { drawMove(it, viewport, layout, dark) }
        data.marks.visibleMarks(from, to).forEach { drawMark(it, viewport, layout, dark, strokes) }
        val shownDrag = drag
        state.labels.forEachVisible(from, to) { label ->
            val selected = state.selection?.let { it.startMillis >= label.startMillis && it.startMillis < label.endMillis } == true
            drawLabel(
                label, shownDrag?.startOf(label) ?: label.startMillis, shownDrag?.endOf(label) ?: label.endMillis,
                viewport, layout, dark, texts, classNames, if (selected) colors.onSurface else null, strokes,
            )
        }
        drawSpeed(data, viewport, layout, colors.onSurface, texts, maxSpeedText)
        val span = shownDrag?.selectionSpan(state.selection) ?: state.selection?.let { it.startMillis to it.endMillis }
        if (span != null) drawSelection(span.first, span.second, viewport, layout, colors.primary)
        state.disagreements.visibleStretches(from, to).forEach { drawDisagreement(it, viewport, layout, colors.onSurface) }
        state.playheadMillis?.let {
            val y = viewport.yOf(it, height)
            drawLine(colors.primary, Offset(layout.gutterPx, y), Offset(layout.widthPx, y), strokeWidth = 1.dp.toPx())
        }
    }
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
    val target = dragTargetAt(
        down.position.x, down.position.y, layout(), viewport, height, selection, labels, SNAP_REACH.toPx(), state().readOnly,
    )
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

/** "Timeline 14:00–16:00, mostly Vehicle": the span on screen and the class most of it is in; recomputed only when the span's minutes change. */
@Composable
private fun timelineSummary(viewport: TimelineViewport, data: TimelineData, time: DateTimeFormatter): String {
    val topMinute = viewport.topMillis / MILLIS_PER_MINUTE
    val startMinute = (viewport.topMillis - viewport.spanMillis) / MILLIS_PER_MINUTE
    val (span, activityClass) = remember(data, startMinute, topMinute, viewport.spanMillis, time) {
        val range = time.format(Instant.ofEpochMilli(viewport.topMillis - viewport.spanMillis)) to time.format(Instant.ofEpochMilli(viewport.topMillis))
        range to visibleSummary(viewport, data.bars, data.estimateMaxAge)
    }
    return if (activityClass == null) {
        stringResource(R.string.timeline_summary_empty, span.first, span.second)
    } else {
        stringResource(R.string.timeline_summary, span.first, span.second, stringResource(activityClass.label()))
    }
}

private class Strokes(val thin: Stroke, val thick: Stroke, val ring: Stroke)

/** The measured texts, so the draw path measures each one once. */
private class TextCache(
    private val measurer: TextMeasurer,
    val colors: ColorScheme,
    private val timeFormat: DateTimeFormatter,
    private val dateFormat: DateTimeFormatter,
) {
    private val ticks = HashMap<Long, TextLayoutResult>()
    private val days = HashMap<Long, TextLayoutResult>()
    private val labels = HashMap<Long, Pair<Label, TextLayoutResult>>()
    private var speed: Pair<String, TextLayoutResult>? = null

    fun tick(tick: Tick): TextLayoutResult {
        if (ticks.size > MAX_CACHED) ticks.clear()
        return ticks.getOrPut(tick.timeMillis) {
            val style = TextStyle(fontSize = if (tick.isHour) 10.sp else 9.sp, color = colors.onSurfaceVariant)
            measurer.measure(timeFormat.format(Instant.ofEpochMilli(tick.timeMillis)), style)
        }
    }

    fun day(boundary: DayBoundary): TextLayoutResult = days.getOrPut(boundary.timeMillis) {
        measurer.measure(dateFormat.format(boundary.date), TextStyle(fontSize = 10.sp, color = colors.primary))
    }

    fun label(label: Label, className: String, widthPx: Int): TextLayoutResult {
        labels[label.id]?.let { (measured, text) -> if (measured == label && text.layoutInput.constraints.maxWidth == widthPx) return text }
        val text = measurer.measure(
            label.note?.let { "$className\n$it" } ?: className,
            TextStyle(fontSize = 10.sp, color = LABEL_TEXT),
            overflow = TextOverflow.Ellipsis,
            maxLines = 3,
            constraints = Constraints(maxWidth = widthPx),
        )
        labels[label.id] = label to text
        return text
    }

    fun speed(text: String): TextLayoutResult = speed?.takeIf { it.first == text }?.second
        ?: measurer.measure(text, TextStyle(fontSize = 9.sp, color = colors.onSurfaceVariant)).also { speed = text to it }
}

private fun DrawScope.drawGutter(viewport: TimelineViewport, layout: TimelineLayout, zone: ZoneId, texts: TextCache) {
    val height = size.height
    val from = viewport.topMillis - viewport.spanMillis
    ticks(from, viewport.topMillis, tickStepMinutes(viewport.spanMillis, height, TICK_MIN_GAP.toPx()), zone).forEach { tick ->
        val y = viewport.yOf(tick.timeMillis, height)
        val length = (if (tick.isHour) 8.dp else 4.dp).toPx()
        drawLine(texts.colors.outlineVariant, Offset(layout.gutterPx - length, y), Offset(layout.gutterPx, y), strokeWidth = 1.dp.toPx())
        val text = texts.tick(tick)
        drawText(text, topLeft = Offset(2.dp.toPx(), y - text.size.height / 2f))
    }
    dayBoundaries(from, viewport.topMillis, zone).forEach { day ->
        val y = viewport.yOf(day.timeMillis, height)
        drawLine(texts.colors.primary, Offset(0f, y), Offset(layout.widthPx, y), strokeWidth = 1.dp.toPx())
        drawText(texts.day(day), topLeft = Offset(layout.gutterPx + 4.dp.toPx(), y + 2.dp.toPx()))
    }
}

/** A recording gap: hatched across all lanes, only the part on screen. */
private fun DrawScope.drawGap(gap: Stretch, viewport: TimelineViewport, layout: TimelineLayout, color: Color) {
    val top = viewport.yOf(gap.endMillis, size.height).coerceAtLeast(0f)
    val bottom = viewport.yOf(gap.startMillis, size.height).coerceAtMost(size.height)
    if (bottom <= top) return
    hatch(layout.gutterPx, top, layout.widthPx, bottom, color)
}

private fun DrawScope.hatch(left: Float, top: Float, right: Float, bottom: Float, color: Color) {
    clipRect(left, top, right, bottom) {
        val step = HATCH_STEP.toPx()
        var x = left - (bottom - top)
        while (x < right) {
            drawLine(color, Offset(x, bottom), Offset(x + bottom - top, top), strokeWidth = 1.dp.toPx())
            x += step
        }
    }
}

/** One estimate's stacked bar; Unknown is a surface fill with a grey outline and a 45° hatch, since white would vanish on a light surface. */
private fun DrawScope.drawBar(bar: EstimateBar, viewport: TimelineViewport, layout: TimelineLayout, dark: Boolean, surface: Color, strokes: Strokes) {
    val top = viewport.yOf(bar.endMillis, size.height)
    val bottom = viewport.yOf(bar.startMillis, size.height)
    val barHeight = maxOf(bottom - top, 1f)
    val left = layout.activity.startPx
    val width = layout.activity.widthPx
    bar.segments.forEach { segment ->
        val x0 = left + segment.from * width
        val x1 = left + segment.to * width - if (segment.to < 1f) SEGMENT_GAP_PX else 0f
        if (x1 <= x0) return@forEach
        val origin = Offset(x0, top)
        val extent = Size(x1 - x0, barHeight)
        if (segment.activityClass == ActivityClass.UNKNOWN) {
            val grey = Color(ActivityColors.unknownRing())
            drawRect(surface, origin, extent)
            hatch(x0, top, x1, top + barHeight, grey)
            drawRect(grey, origin, extent, style = strokes.thin)
        } else {
            drawRect(Color(ActivityColors.fill(segment.activityClass, dark)), origin, extent)
        }
    }
}

/** A Move is a thin spine from its first loc to its last, in its class colour (the grey of Unknown rings without one). */
private fun DrawScope.drawMove(move: MoveSpan, viewport: TimelineViewport, layout: TimelineLayout, dark: Boolean) {
    val centerX = layout.detection.startPx + layout.detection.widthPx / 2
    val color = if (move.activityClass == ActivityClass.UNKNOWN) ActivityColors.unknownRing() else ActivityColors.fill(move.activityClass, dark)
    drawLine(
        Color(color),
        Offset(centerX, viewport.yOf(move.startMillis, size.height)),
        Offset(centerX, viewport.yOf(move.endMillis, size.height)),
        strokeWidth = MOVE_WIDTH.toPx(),
    )
}

/** A stationary period is a grey band; a loc is a thin tick in its class colour, or a hollow ring when its class is Unknown. */
private fun DrawScope.drawMark(mark: TrackMark, viewport: TimelineViewport, layout: TimelineLayout, dark: Boolean, strokes: Strokes) {
    val lane = layout.detection
    val centerX = lane.startPx + lane.widthPx / 2
    val bottom = viewport.yOf(mark.startMillis, size.height)
    when (mark.point) {
        is TrackPoint.Stationary -> {
            val top = viewport.yOf(mark.endMillis, size.height)
            val bandHeight = maxOf(bottom - top, MIN_BAND.toPx())
            drawRect(
                Color(ActivityColors.fill(ActivityClass.STILL, dark)),
                Offset(lane.startPx + BAND_INSET.toPx(), bottom - bandHeight),
                Size(lane.widthPx - 2 * BAND_INSET.toPx(), bandHeight),
            )
        }
        is TrackPoint.Single ->
            if (mark.activityClass == ActivityClass.UNKNOWN) {
                drawCircle(Color(ActivityColors.unknownRing()), TICK_RING_RADIUS.toPx(), Offset(centerX, bottom), style = strokes.ring)
            } else {
                drawLine(
                    Color(ActivityColors.fill(mark.activityClass, dark)),
                    Offset(centerX - TICK_HALF_WIDTH.toPx(), bottom),
                    Offset(centerX + TICK_HALF_WIDTH.toPx(), bottom),
                    strokeWidth = 2.dp.toPx(),
                )
            }
    }
}

/** A label block in its class colour, with its class and note when the block is tall enough; [outline] marks the selected one. */
private fun DrawScope.drawLabel(
    label: Label,
    startMillis: Long,
    endMillis: Long,
    viewport: TimelineViewport,
    layout: TimelineLayout,
    dark: Boolean,
    texts: TextCache,
    classNames: Map<ActivityClass, String>,
    outline: Color?,
    strokes: Strokes,
) {
    val lane = layout.labels
    val top = viewport.yOf(endMillis, size.height)
    val height = maxOf(viewport.yOf(startMillis, size.height) - top, 1f)
    val activityClass = ActivityClass.valueOf(label.labelClass.name)
    val origin = Offset(lane.startPx, top)
    val extent = Size(lane.widthPx, height)
    drawRect(Color(ActivityColors.fill(activityClass, dark)), origin, extent)
    drawRect(outline ?: Color(ActivityColors.outline(dark)), origin, extent, style = if (outline != null) strokes.thick else strokes.thin)
    val pad = 4.dp.toPx()
    val width = (lane.widthPx - 2 * pad).toInt()
    // The text stays on screen while a tall block is scrolled partly past the top.
    val visibleTop = maxOf(top, 0f)
    val room = top + height - visibleTop
    if (width <= 0 || room < MIN_TEXT_HEIGHT.toPx()) return
    val text = texts.label(label, classNames.getValue(activityClass), width)
    clipRect(lane.startPx, visibleTop, lane.endPx, top + height) {
        drawText(text, topLeft = Offset(lane.startPx + pad, visibleTop + pad / 2))
    }
}

/** The speed sparkline, 0 at the lane's left and the range's maximum at its right; broken across recording gaps. */
private fun DrawScope.drawSpeed(data: TimelineData, viewport: TimelineViewport, layout: TimelineLayout, color: Color, texts: TextCache, maxText: String) {
    val lane = layout.speed
    if (data.maxSpeed <= 0f) return
    val from = viewport.topMillis - viewport.spanMillis
    val maxGapMillis = data.maxGap.toMillis()
    var lastX = 0f
    var lastY = 0f
    val millisPerPixel = maxOf(1L, reachMillis(1f, viewport, size.height))
    // One point before the screen, so the line runs off its edge.
    data.speeds.forEachThinned(maxOf(data.speeds.firstIndexFrom(from) - 1, 0), viewport.topMillis, millisPerPixel, maxGapMillis) { time, speed, joined ->
        val x = lane.startPx + lane.widthPx * speed / data.maxSpeed
        val y = viewport.yOf(time, size.height)
        if (joined) {
            drawLine(color, Offset(lastX, lastY), Offset(x, y), strokeWidth = 1.5.dp.toPx())
        } else {
            drawCircle(color, 1.dp.toPx(), Offset(x, y))
        }
        lastX = x
        lastY = y
    }
    val text = texts.speed(maxText)
    drawText(text, topLeft = Offset(lane.endPx - text.size.width, 2.dp.toPx()))
}

/** The selected range: a translucent band over the lanes, with a line and a grip at each end. */
private fun DrawScope.drawSelection(fromMillis: Long, toMillis: Long, viewport: TimelineViewport, layout: TimelineLayout, color: Color) {
    val top = viewport.yOf(toMillis, size.height)
    val bottom = viewport.yOf(fromMillis, size.height)
    drawRect(color.copy(alpha = SELECTION_ALPHA), Offset(layout.gutterPx, top), Size(layout.widthPx - layout.gutterPx, bottom - top))
    drawHandle(top, layout, color)
    drawHandle(bottom, layout, color)
}

private fun DrawScope.drawHandle(y: Float, layout: TimelineLayout, color: Color) {
    drawLine(color, Offset(layout.gutterPx, y), Offset(layout.widthPx, y), strokeWidth = 2.dp.toPx())
    drawCircle(color, HANDLE_RADIUS.toPx(), Offset(layout.gutterPx + HANDLE_RADIUS.toPx(), y))
}

/** A dark mark at the gutter's edge beside a labelled stretch where detection differs. */
private fun DrawScope.drawDisagreement(stretch: Stretch, viewport: TimelineViewport, layout: TimelineLayout, color: Color) {
    val top = viewport.yOf(stretch.endMillis, size.height)
    val height = maxOf(viewport.yOf(stretch.startMillis, size.height) - top, MIN_BAND.toPx())
    drawRect(color, Offset(layout.gutterPx - DISAGREEMENT_WIDTH.toPx(), top), Size(DISAGREEMENT_WIDTH.toPx(), height))
}

/** Calls [action] for each label (in time order, not overlapping) that overlaps `(fromMillis, toMillis)`. */
private inline fun List<Label>.forEachVisible(fromMillis: Long, toMillis: Long, action: (Label) -> Unit) {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid].endMillis > fromMillis) high = mid else low = mid + 1
    }
    var index = low
    while (index < size && this[index].startMillis < toMillis) action(this[index++])
}

private const val MILLIS_PER_MINUTE = 60_000L
private const val DOUBLE_TAP_ZOOM = 2f
private const val KMH_PER_MPS = 3.6f
private const val MAX_CACHED = 500
private const val SELECTION_ALPHA = 0.18f
private val LABEL_TEXT = Color(0xFF111111)
private val HIT_RADIUS = 24.dp
private val SNAP_REACH = 12.dp
private val TICK_MIN_GAP = 40.dp
private val MOVE_WIDTH = 4.dp
/** The surface-coloured gap between the segments of a bar: 2 px, whatever the density. */
private const val SEGMENT_GAP_PX = 2f
private val HATCH_STEP = 6.dp
private val MIN_BAND = 3.dp
private val BAND_INSET = 4.dp
private val TICK_HALF_WIDTH = 7.dp
private val TICK_RING_RADIUS = 4.dp
private val HANDLE_RADIUS = 6.dp
private val DISAGREEMENT_WIDTH = 4.dp
private val MIN_TEXT_HEIGHT = 16.dp
