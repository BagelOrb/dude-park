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
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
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
    data.bars.visibleIn(from, to).forEach { drawBar(it, frame) }
    data.periods.visiblePeriods(from, to).forEach { drawPeriod(it, frame) }
    data.marks.visibleMarks(from, to).forEach { drawMark(it, frame) }
    drawSpeed(data, frame)
    val span = drag?.selectionSpan(state.selection) ?: state.selection?.let { it.startMillis to it.endMillis }
    if (span != null) drawSelection(span.first, span.second, frame)
    state.playheadMillis?.let {
        val y = viewport.yOf(it, height)
        drawLine(colors.primary, Offset(layout.gutterPx, y), Offset(layout.widthPx, y), strokeWidth = 1.dp.toPx())
    }
}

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

/** One estimate's stacked bar. */
private fun DrawScope.drawBar(bar: EstimateBar, frame: TimelineFrame) {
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
        drawRect(Color(ActivityColors.fill(segment.activityClass, frame.dark)), Offset(x0, top), Size(x1 - x0, barHeight))
    }
}

/** An activity period is a band down the Detected lane, in its class colour. */
private fun DrawScope.drawPeriod(period: ActivityPeriod, frame: TimelineFrame) {
    val viewport = frame.viewport
    val lane = frame.layout.detection
    val top = viewport.yOf(period.endMillis, size.height)
    val bottom = viewport.yOf(period.startMillis, size.height)
    drawRect(
        Color(ActivityColors.fill(period.activityClass, frame.dark)),
        Offset(lane.startPx + (lane.widthPx - PERIOD_WIDTH.toPx()) / 2, top),
        Size(PERIOD_WIDTH.toPx(), maxOf(bottom - top, 1f)),
    )
}

/**
 * A stationary period is a block and a loc a thin tick, both wider than the band of the period they lie in and in its colour; the
 * block has the dots' relief outline, so that it shows on the band.
 */
private fun DrawScope.drawMark(mark: TrackMark, frame: TimelineFrame) {
    val viewport = frame.viewport
    val lane = frame.layout.detection
    val centerX = lane.startPx + lane.widthPx / 2
    val bottom = viewport.yOf(mark.startMillis, size.height)
    val color = Color(ActivityColors.fill(mark.activityClass, frame.dark))
    when (mark.point) {
        is TrackPoint.Stationary -> {
            val top = viewport.yOf(mark.endMillis, size.height)
            val blockHeight = maxOf(bottom - top, MIN_BLOCK.toPx())
            val inset = BLOCK_INSET.toPx()
            val width = lane.widthPx - 2 * inset
            drawRect(color, Offset(lane.startPx + inset, bottom - blockHeight), Size(width, blockHeight))
            val ring = 1.dp.toPx()
            drawRect(
                Color(ActivityColors.outline(frame.dark)),
                Offset(lane.startPx + inset + ring / 2, bottom - blockHeight + ring / 2),
                Size(width - ring, blockHeight - ring),
                style = Stroke(ring),
            )
        }
        is TrackPoint.Single ->
            drawLine(
                color,
                Offset(centerX - TICK_HALF_WIDTH.toPx(), bottom),
                Offset(centerX + TICK_HALF_WIDTH.toPx(), bottom),
                strokeWidth = 2.dp.toPx(),
            )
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
private val PERIOD_WIDTH = 10.dp
/** The surface-coloured gap between the segments of a bar: 2 px, whatever the density. */
private const val SEGMENT_GAP_PX = 2f
private val HATCH_STEP = 6.dp
private val MIN_BLOCK = 3.dp
private val BLOCK_INSET = 2.dp
private val TICK_HALF_WIDTH = 7.dp
private val HANDLE_RADIUS = 6.dp
