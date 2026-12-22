package com.bagelorb.dudepark.feature.timeline

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.ui.ActivityColors
import com.bagelorb.dudepark.core.ui.label
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.labels.Stretch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What one frame is drawn with: where things are and how they look. */
internal class TimelineFrame(
    val viewport: TimelineViewport,
    val layout: TimelineLayout,
    val dark: Boolean,
    val colors: ColorScheme,
    val texts: TextCache,
    val strokes: Strokes,
    val classNames: Map<ActivityClass, String>,
    val maxSpeedText: String,
)

/** The whole Canvas, back to front; [drag] is the drag in progress, shown before it is stored. */
internal fun DrawScope.drawTimeline(frame: TimelineFrame, state: TimelineUiState, data: TimelineData, drag: DragState?) {
    val height = size.height
    val viewport = frame.viewport
    val layout = frame.layout
    val colors = frame.colors
    val to = viewport.topMillis
    val from = to - viewport.spanMillis
    drawGutter(frame, state.zone)
    data.gaps.visibleStretches(from, to).forEach { drawGap(it, frame) }
    val surface = Color(ActivityColors.surface(frame.dark))
    data.bars.visibleIn(from, to).forEach { drawBar(it, frame, surface) }
    data.moves.filter { it.endMillis >= from && it.startMillis <= to }.forEach { drawMove(it, frame) }
    data.marks.visibleMarks(from, to).forEach { drawMark(it, frame) }
    drawLabels(frame, state, drag)
    drawSpeed(data, frame)
    val span = drag?.selectionSpan(state.selection) ?: state.selection?.let { it.startMillis to it.endMillis }
    if (span != null) drawSelection(span.first, span.second, frame)
    state.disagreements.visibleStretches(from, to).forEach { drawDisagreement(it, frame) }
    state.playheadMillis?.let {
        val y = viewport.yOf(it, height)
        drawLine(colors.primary, Offset(layout.gutterPx, y), Offset(layout.widthPx, y), strokeWidth = 1.dp.toPx())
    }
}

internal class Strokes(val thin: Stroke, val thick: Stroke, val ring: Stroke)

/** The measured texts, so the draw path measures each one once. */
internal class TextCache(
    private val measurer: TextMeasurer,
    private val colors: ColorScheme,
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

private fun DrawScope.drawGutter(frame: TimelineFrame, zone: ZoneId) {
    val viewport = frame.viewport
    val layout = frame.layout
    val texts = frame.texts
    val height = size.height
    val from = viewport.topMillis - viewport.spanMillis
    ticks(from, viewport.topMillis, tickStepMinutes(viewport.spanMillis, height, TICK_MIN_GAP.toPx()), zone).forEach { tick ->
        val y = viewport.yOf(tick.timeMillis, height)
        val length = (if (tick.isHour) 8.dp else 4.dp).toPx()
        drawLine(frame.colors.outlineVariant, Offset(layout.gutterPx - length, y), Offset(layout.gutterPx, y), strokeWidth = 1.dp.toPx())
        val text = texts.tick(tick)
        drawText(text, topLeft = Offset(2.dp.toPx(), y - text.size.height / 2f))
    }
    dayBoundaries(from, viewport.topMillis, zone).forEach { day ->
        val y = viewport.yOf(day.timeMillis, height)
        drawLine(frame.colors.primary, Offset(0f, y), Offset(layout.widthPx, y), strokeWidth = 1.dp.toPx())
        drawText(texts.day(day), topLeft = Offset(layout.gutterPx + 4.dp.toPx(), y + 2.dp.toPx()))
    }
}

/** A recording gap: hatched across all lanes, only the part on screen. */
private fun DrawScope.drawGap(gap: Stretch, frame: TimelineFrame) {
    val viewport = frame.viewport
    val layout = frame.layout
    val top = viewport.yOf(gap.endMillis, size.height).coerceAtLeast(0f)
    val bottom = viewport.yOf(gap.startMillis, size.height).coerceAtMost(size.height)
    if (bottom <= top) return
    hatch(layout.gutterPx, top, layout.widthPx, bottom, frame.colors.outlineVariant)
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

/**
 * One estimate's stacked bar; Unknown is a surface fill with a grey outline and a 45° hatch, since white would vanish on a light
 * surface.
 */
private fun DrawScope.drawBar(bar: EstimateBar, frame: TimelineFrame, surface: Color) {
    val viewport = frame.viewport
    val layout = frame.layout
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
            drawRect(grey, origin, extent, style = frame.strokes.thin)
        } else {
            drawRect(Color(ActivityColors.fill(segment.activityClass, frame.dark)), origin, extent)
        }
    }
}

/** A Move is a thin spine from its first loc to its last, in its class colour (the grey of Unknown rings without one). */
private fun DrawScope.drawMove(move: MoveSpan, frame: TimelineFrame) {
    val viewport = frame.viewport
    val lane = frame.layout.detection
    val centerX = lane.startPx + lane.widthPx / 2
    val color = if (move.activityClass == ActivityClass.UNKNOWN) {
        ActivityColors.unknownRing()
    } else {
        ActivityColors.fill(move.activityClass, frame.dark)
    }
    drawLine(
        Color(color),
        Offset(centerX, viewport.yOf(move.startMillis, size.height)),
        Offset(centerX, viewport.yOf(move.endMillis, size.height)),
        strokeWidth = MOVE_WIDTH.toPx(),
    )
}

/** A stationary period is a grey band; a loc is a thin tick in its class colour, or a hollow ring when its class is Unknown. */
private fun DrawScope.drawMark(mark: TrackMark, frame: TimelineFrame) {
    val viewport = frame.viewport
    val lane = frame.layout.detection
    val centerX = lane.startPx + lane.widthPx / 2
    val bottom = viewport.yOf(mark.startMillis, size.height)
    when (mark.point) {
        is TrackPoint.Stationary -> {
            val top = viewport.yOf(mark.endMillis, size.height)
            val bandHeight = maxOf(bottom - top, MIN_BAND.toPx())
            drawRect(
                Color(ActivityColors.fill(ActivityClass.STILL, frame.dark)),
                Offset(lane.startPx + BAND_INSET.toPx(), bottom - bandHeight),
                Size(lane.widthPx - 2 * BAND_INSET.toPx(), bandHeight),
            )
        }
        is TrackPoint.Single ->
            if (mark.activityClass == ActivityClass.UNKNOWN) {
                drawCircle(
                    Color(ActivityColors.unknownRing()),
                    TICK_RING_RADIUS.toPx(),
                    Offset(centerX, bottom),
                    style = frame.strokes.ring,
                )
            } else {
                drawLine(
                    Color(ActivityColors.fill(mark.activityClass, frame.dark)),
                    Offset(centerX - TICK_HALF_WIDTH.toPx(), bottom),
                    Offset(centerX + TICK_HALF_WIDTH.toPx(), bottom),
                    strokeWidth = 2.dp.toPx(),
                )
            }
    }
}

private fun DrawScope.drawLabels(frame: TimelineFrame, state: TimelineUiState, drag: DragState?) {
    val to = frame.viewport.topMillis
    state.labels.forEachVisible(to - frame.viewport.spanMillis, to) { label ->
        val selected = state.selection?.let { it.startMillis >= label.startMillis && it.startMillis < label.endMillis } == true
        drawLabel(frame, label, drag?.startOf(label) ?: label.startMillis, drag?.endOf(label) ?: label.endMillis, selected)
    }
}

/** A label block in its class colour, with its class and note when the block is tall enough; the [selected] one is outlined. */
private fun DrawScope.drawLabel(frame: TimelineFrame, label: Label, startMillis: Long, endMillis: Long, selected: Boolean) {
    val viewport = frame.viewport
    val lane = frame.layout.labels
    val dark = frame.dark
    val strokes = frame.strokes
    val outline = if (selected) frame.colors.onSurface else null
    val top = viewport.yOf(endMillis, size.height)
    val height = maxOf(viewport.yOf(startMillis, size.height) - top, 1f)
    val activityClass = label.labelClass.activityClass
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
    val text = frame.texts.label(label, frame.classNames.getValue(activityClass), width)
    clipRect(lane.startPx, visibleTop, lane.endPx, top + height) {
        drawText(text, topLeft = Offset(lane.startPx + pad, visibleTop + pad / 2))
    }
}

/** The speed sparkline, 0 at the lane's left and the range's maximum at its right; broken across recording gaps. */
private fun DrawScope.drawSpeed(data: TimelineData, frame: TimelineFrame) {
    val viewport = frame.viewport
    val color = frame.colors.onSurface
    val lane = frame.layout.speed
    if (data.maxSpeed <= 0f) return
    val from = viewport.topMillis - viewport.spanMillis
    val maxGapMillis = data.maxGap.toMillis()
    var lastX = 0f
    var lastY = 0f
    val millisPerPixel = maxOf(1L, reachMillis(1f, viewport, size.height))
    // One point before the screen, so the line runs off its edge.
    val first = maxOf(data.speeds.firstIndexFrom(from) - 1, 0)
    data.speeds.forEachThinned(first, viewport.topMillis, millisPerPixel, maxGapMillis) { time, speed, joined ->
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
    val text = frame.texts.speed(frame.maxSpeedText)
    drawText(text, topLeft = Offset(lane.endPx - text.size.width, 2.dp.toPx()))
}

/** The selected range: a translucent band over the lanes, with a line and a grip at each end. */
private fun DrawScope.drawSelection(fromMillis: Long, toMillis: Long, frame: TimelineFrame) {
    val viewport = frame.viewport
    val layout = frame.layout
    val color = frame.colors.primary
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
private fun DrawScope.drawDisagreement(stretch: Stretch, frame: TimelineFrame) {
    val viewport = frame.viewport
    val layout = frame.layout
    val color = frame.colors.onSurface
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

private const val MAX_CACHED = 500
private const val SELECTION_ALPHA = 0.18f
private val LABEL_TEXT = Color(0xFF111111)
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
