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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.ui.ActivityColors
import com.bagelorb.dudepark.domain.detection.TrackPoint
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
    drawSpeed(data, frame)
    val span = drag?.selectionSpan(state.selection) ?: state.selection?.let { it.startMillis to it.endMillis }
    if (span != null) drawSelection(span.first, span.second, frame)
    state.playheadMillis?.let {
        val y = viewport.yOf(it, height)
        drawLine(colors.primary, Offset(layout.gutterPx, y), Offset(layout.widthPx, y), strokeWidth = 1.dp.toPx())
    }
}

internal class Strokes(val thin: Stroke, val ring: Stroke)

/** The measured texts, so the draw path measures each one once. */
internal class TextCache(
    private val measurer: TextMeasurer,
    private val colors: ColorScheme,
    private val timeFormat: DateTimeFormatter,
    private val dateFormat: DateTimeFormatter,
) {
    private val ticks = HashMap<Long, TextLayoutResult>()
    private val days = HashMap<Long, TextLayoutResult>()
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

private const val MAX_CACHED = 500
private const val SELECTION_ALPHA = 0.18f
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
