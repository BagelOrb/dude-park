package com.bagelorb.dudepark.feature.timeline

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.ui.ActivityColors
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What one frame is drawn with: where things are and how they look. */
internal class TimelineFrame(
    val viewport: TimelineViewport,
    val gutterPx: Float,
    val dark: Boolean,
    val colors: ColorScheme,
    val texts: TextCache,
)

/** The whole Canvas, back to front; [drag] is the drag in progress, shown before it is stored. */
internal fun DrawScope.drawTimeline(frame: TimelineFrame, state: TimelineUiState, data: TimelineData, drag: DragState?) {
    val viewport = frame.viewport
    drawHours(frame, state.zone)
    data.periods.visiblePeriods(viewport.topMillis, viewport.bottomMillis).forEach { drawEvent(it, frame) }
    drawDays(frame, state.zone)
    drawNow(state.nowMillis, frame)
    val span = drag?.selectionSpan(state.selection) ?: state.selection?.let { it.startMillis to it.endMillis }
    if (span != null) drawSelection(span.first, span.second, frame)
    state.playheadMillis?.let { drawLineAt(viewport.yOf(it, size.height), frame.colors.primary, from = frame.gutterPx) }
}

/** The measured texts, so the draw path measures each one once. */
internal class TextCache(
    private val measurer: TextMeasurer,
    private val colors: ColorScheme,
    private val timeFormat: DateTimeFormatter,
    private val dateFormat: DateTimeFormatter,
    private val classNames: Map<ActivityClass, String>,
) {
    private data class EventKey(val lines: List<String>, val widthPx: Int)

    private val ticks = HashMap<Long, TextLayoutResult>()
    private val days = HashMap<Long, TextLayoutResult>()
    private val events = HashMap<EventKey, TextLayoutResult>()

    /** The heights of a line in the gutter and in an event. */
    val tickLinePx: Int = measurer.measure("0", TextStyle(fontSize = TICK_SIZE)).size.height
    val eventLinePx: Int = measurer.measure("0", EVENT_STYLE).size.height

    /** The widest time of a whole hour. */
    private val tickWidthPx: Int = (0L until HOURS_PER_DAY).maxOf {
        measurer.measure(timeOf(it * MILLIS_PER_HOUR), TextStyle(fontSize = TICK_SIZE)).size.width
    }

    /** The gutter's width: wider than usual when the times need it (12-hour times in large text). */
    fun gutterPx(density: Density): Float = with(density) {
        maxOf(GUTTER_MIN_WIDTH.toPx(), tickWidthPx + (TICK_START * 2 + TICK_LENGTH).toPx())
    }

    fun tick(tick: Tick): TextLayoutResult = ticks.cached(tick.timeMillis) {
        measurer.measure(timeOf(tick.timeMillis), TextStyle(fontSize = TICK_SIZE, color = colors.onSurfaceVariant))
    }

    fun day(boundary: DayBoundary): TextLayoutResult = days.cached(boundary.timeMillis) {
        measurer.measure(dateFormat.format(boundary.date), TextStyle(fontSize = 11.sp, color = colors.onPrimary))
    }

    /** The text of [period] in a block [blockPx] high, cut off at [widthPx]; null when not even a line fits. */
    fun event(period: ActivityPeriod, blockPx: Float, widthPx: Int, paddingPx: Float): TextLayoutResult? {
        if (blockPx < eventLinePx || widthPx <= 0) return null
        val times = "${timeOf(period.startMillis)}–${timeOf(period.endMillis)}"
        val lines = eventText(classNames.getValue(period.activityClass), times, blockPx, eventLinePx.toFloat(), paddingPx)
        return events.cached(EventKey(lines, widthPx)) {
            val text = buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Medium)) { append(lines.first()) }
                lines.drop(1).forEach { append("\n$it") }
            }
            measurer.measure(
                text, EVENT_STYLE, TextOverflow.Ellipsis, maxLines = lines.size, constraints = Constraints(maxWidth = widthPx),
            )
        }
    }

    private fun timeOf(millis: Long) = timeFormat.format(Instant.ofEpochMilli(millis))

    private inline fun <K> HashMap<K, TextLayoutResult>.cached(key: K, measure: () -> TextLayoutResult): TextLayoutResult {
        if (size > MAX_CACHED) clear()
        return getOrPut(key, measure)
    }
}

/** A line across the whole width at every hour, and the times in the gutter: of every hour if they fit, zoomed in also in between. */
private fun DrawScope.drawHours(frame: TimelineFrame, zone: ZoneId) {
    val viewport = frame.viewport
    val step = labelStepMinutes(viewport.spanMillis, size.height, TICK_MIN_GAP.toPx(), frame.texts.tickLinePx.toFloat())
    ticks(viewport.topMillis, viewport.bottomMillis, minOf(step, MINUTES_PER_HOUR), zone).forEach { tick ->
        val y = viewport.yOf(tick.timeMillis, size.height)
        val left = frame.gutterPx - TICK_LENGTH.toPx()
        drawLineAt(y, frame.colors.outlineVariant, from = left, to = if (tick.isHour) size.width else frame.gutterPx)
    }
    var free = 0f
    ticks(viewport.topMillis, viewport.bottomMillis, step, zone).forEach { tick ->
        val text = frame.texts.tick(tick)
        // Beside its line, but whole when that is at the top edge: a day starts there.
        val top = (viewport.yOf(tick.timeMillis, size.height) - text.size.height / 2f).coerceAtLeast(0f)
        // That one is lower than its line, so the next can be in its way.
        if (top < free) return@forEach
        drawText(text, topLeft = Offset(TICK_START.toPx(), top))
        free = top + text.size.height
    }
}

/** At each midnight a line and, at the right and over the events, the date of the day that starts there. */
private fun DrawScope.drawDays(frame: TimelineFrame, zone: ZoneId) {
    val viewport = frame.viewport
    dayBoundaries(viewport.topMillis, viewport.bottomMillis, zone).forEach { day ->
        val y = viewport.yOf(day.timeMillis, size.height)
        val text = frame.texts.day(day)
        val padding = 6.dp.toPx()
        val box = Size(text.size.width + 2 * padding, text.size.height + padding)
        val left = size.width - box.width - EVENT_END.toPx()
        drawLineAt(y, frame.colors.primary, from = frame.gutterPx - TICK_LENGTH.toPx())
        drawRoundRect(frame.colors.primary, Offset(left, y), box, CornerRadius(EVENT_RADIUS.toPx()))
        drawText(text, topLeft = Offset(left + padding, y + padding / 2))
    }
}

/** An activity period is an event: a rounded block in its class colour with the class and its times written in it. */
private fun DrawScope.drawEvent(period: ActivityPeriod, frame: TimelineFrame) {
    val top = frame.viewport.yOf(period.startMillis, size.height)
    val end = frame.viewport.yOf(period.endMillis, size.height)
    // A sliver of the background between events that touch, where there is room for it.
    val height = maxOf(end - top - EVENT_GAP.toPx(), EVENT_MIN_HEIGHT.toPx())
    val left = frame.gutterPx + EVENT_START.toPx()
    val width = size.width - left - EVENT_END.toPx()
    if (width <= 0) return
    drawRoundRect(
        Color(ActivityColors.fill(period.activityClass, frame.dark)),
        Offset(left, top),
        Size(width, height),
        CornerRadius(minOf(EVENT_RADIUS.toPx(), height / 2)),
    )
    val indent = EVENT_TEXT_INDENT.toPx()
    val padding = EVENT_TEXT_PADDING.toPx()
    val text = frame.texts.event(period, height, (width - 2 * indent).toInt(), padding) ?: return
    drawText(text, topLeft = Offset(left + indent, eventTextTop(top, top + height, text.size.height.toFloat(), padding)))
}

/** The present: a line in a colour of its own, starting with a dot at the gutter. */
private fun DrawScope.drawNow(nowMillis: Long, frame: TimelineFrame) {
    val y = frame.viewport.yOf(nowMillis, size.height)
    if (y < 0 || y > size.height) return
    drawLineAt(y, frame.colors.error, from = frame.gutterPx, widthPx = 2.dp.toPx())
    drawCircle(frame.colors.error, NOW_RADIUS.toPx(), Offset(frame.gutterPx, y))
}

/** The selected range: a translucent band over the events, with a line and a grip at each end. */
private fun DrawScope.drawSelection(fromMillis: Long, toMillis: Long, frame: TimelineFrame) {
    val color = frame.colors.primary
    val top = frame.viewport.yOf(fromMillis, size.height)
    val bottom = frame.viewport.yOf(toMillis, size.height)
    drawRect(color.copy(alpha = SELECTION_ALPHA), Offset(frame.gutterPx, top), Size(size.width - frame.gutterPx, bottom - top))
    listOf(top, bottom).forEach { y ->
        drawLineAt(y, color, from = frame.gutterPx, widthPx = 2.dp.toPx())
        drawCircle(color, HANDLE_RADIUS.toPx(), Offset(frame.gutterPx + HANDLE_RADIUS.toPx(), y))
    }
}

private fun DrawScope.drawLineAt(y: Float, color: Color, from: Float, to: Float = size.width, widthPx: Float = 1.dp.toPx()) =
    drawLine(color, Offset(from, y), Offset(to, y), strokeWidth = widthPx)

private const val MAX_CACHED = 500
private const val MINUTES_PER_HOUR = 60
private const val HOURS_PER_DAY = 24L
private const val MILLIS_PER_HOUR = 3_600_000L
private const val SELECTION_ALPHA = 0.18f
private val TICK_MIN_GAP = 40.dp
private val TICK_LENGTH = 4.dp
private val TICK_START = 2.dp
private val GUTTER_MIN_WIDTH = 48.dp
private val TICK_SIZE = 10.sp
private val EVENT_STYLE = TextStyle(fontSize = 12.sp, color = Color(ActivityColors.ON_FILL))
private val EVENT_START = 6.dp
private val EVENT_END = 8.dp
private val EVENT_RADIUS = 6.dp
private val EVENT_GAP = 1.dp
private val EVENT_MIN_HEIGHT = 1.dp
private val EVENT_TEXT_INDENT = 8.dp
private val EVENT_TEXT_PADDING = 4.dp
private val NOW_RADIUS = 5.dp
private val HANDLE_RADIUS = 6.dp
