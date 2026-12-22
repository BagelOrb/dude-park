package com.bagelorb.dudepark.feature.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.MapFocus
import com.bagelorb.dudepark.core.ui.ActivityClass
import com.bagelorb.dudepark.core.ui.ActivityColors
import com.bagelorb.dudepark.core.ui.ActivityLegend
import com.bagelorb.dudepark.core.ui.TimeRangeChips
import com.bagelorb.dudepark.core.ui.confidenceTexts
import com.bagelorb.dudepark.core.ui.label
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The Timeline tab: wires [TimelineViewModel] to [TimelineContent]; [onShowOnMap] opens the Map tab on a place. */
@Composable
fun TimelineScreen(viewModel: TimelineViewModel, onShowOnMap: (MapFocus) -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TimelineContent(
        state = state,
        today = viewModel::today,
        onTimeFilterChange = viewModel::setTimeFilter,
        onScroll = viewModel::scrollBy,
        onZoom = viewModel::zoomBy,
        onShowOnMap = onShowOnMap,
        modifier = modifier,
    )
}

/** The range chips and legend on top, the column headings, and the Canvas with the tap card over it. */
@Composable
fun TimelineContent(
    state: TimelineUiState,
    today: () -> java.time.LocalDate,
    onTimeFilterChange: (com.bagelorb.dudepark.core.settings.TimeFilter) -> Unit,
    onScroll: (dyPx: Float, heightPx: Float) -> Unit,
    onZoom: (factor: Float, focalY: Float, heightPx: Float) -> Unit,
    onShowOnMap: (MapFocus) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = isSystemInDarkTheme()
    var selected by remember { mutableStateOf<TimelineHit?>(null) }
    Column(modifier.fillMaxSize().safeDrawingPadding()) {
        TimeRangeChips(state.filter, today, onTimeFilterChange, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        ActivityLegend(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), dark = dark)
        if (!state.activityPermissionGranted) {
            Text(
                stringResource(R.string.home_activity_no_permission),
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        ColumnHeadings(Modifier.padding(top = 8.dp))
        Box(Modifier.fillMaxWidth().weight(1f)) {
            val data = state.data
            if (data != null) {
                TimelineCanvas(state.viewport, data, dark, selected?.timeMillis, onScroll, onZoom, onTap = { selected = it })
                if (data.bars.isEmpty()) {
                    Card(Modifier.align(Alignment.Center).padding(16.dp)) {
                        Text(stringResource(R.string.timeline_empty), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            selected?.let { hit ->
                HitCard(hit, onShowOnMap, Modifier.align(Alignment.BottomCenter).padding(8.dp).fillMaxWidth())
            }
        }
    }
}

/** "Activity (Google)" over its column and "Track (our detection)" ending at the screen's right edge, over the Track column. */
@Composable
private fun ColumnHeadings(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth()) {
        Spacer(Modifier.width(GUTTER_WIDTH))
        Text(stringResource(R.string.timeline_column_activity), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
        Box(Modifier.width(TRACK_WIDTH)) {
            Text(
                stringResource(R.string.timeline_column_track),
                Modifier.wrapContentWidth(align = Alignment.End, unbounded = true),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * The single Canvas: the time gutter, the Activity column's bars and the Track column's marks, drawn only for the visible span.
 * `scrollable` moves it, `transformable` (pinch only) zooms it around the fingers' middle; a tap picks what is there.
 */
@Composable
private fun TimelineCanvas(
    viewport: TimelineViewport,
    data: TimelineData,
    dark: Boolean,
    selectedMillis: Long?,
    onScroll: (dyPx: Float, heightPx: Float) -> Unit,
    onZoom: (factor: Float, focalY: Float, heightPx: Float) -> Unit,
    onTap: (TimelineHit?) -> Unit,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val colors = MaterialTheme.colorScheme
    var size by remember { mutableStateOf(IntSize.Zero) }
    var focalY by remember { mutableFloatStateOf(0f) }
    val currentViewport by rememberUpdatedState(viewport)
    val currentData by rememberUpdatedState(data)
    val zone = ZoneId.systemDefault()
    val layout = with(density) { TimelineLayout(size.width.toFloat(), GUTTER_WIDTH.toPx(), TRACK_WIDTH.toPx()) }
    val currentLayout by rememberUpdatedState(layout)
    val hitRadiusPx = with(density) { HIT_RADIUS.toPx() }

    val scrollState = rememberScrollableState { delta ->
        // Dragging up gives a positive delta, which shows older time.
        onScroll(-delta, size.height.toFloat())
        delta
    }
    val transformState = rememberTransformableState { zoomChange, _, _ -> onZoom(zoomChange, focalY, size.height.toFloat()) }

    val from = viewport.topMillis - viewport.spanMillis
    val timeFormat = remember(zone) { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(zone) }
    val dateFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    // The description only changes when the span's minutes or its class do, not on every scroll frame.
    val summary = timelineSummary(viewport, data, timeFormat)

    Canvas(
        Modifier
            .fillMaxSize()
            // Bars and stops reach past the visible span; keep them off the headings and chips.
            .clipToBounds()
            .onSizeChanged { size = it }
            .semantics { contentDescription = summary }
            .pointerInput(Unit) {
                // Remember where the fingers are, so a pinch can zoom around them without consuming anything.
                awaitPointerEventScope {
                    while (true) {
                        val pressed = awaitPointerEvent(PointerEventPass.Initial).changes.filter { it.pressed }
                        if (pressed.isNotEmpty()) focalY = pressed.map { it.position.y }.average().toFloat()
                    }
                }
            }
            .scrollable(scrollState, Orientation.Vertical)
            .transformable(transformState, canPan = { false })
            .pointerInput(Unit) {
                detectTapGestures { tap ->
                    onTap(
                        hitTest(
                            tap.x, tap.y, currentLayout, currentViewport, size.height.toFloat(),
                            currentData.bars, currentData.marks, hitRadiusPx,
                        ),
                    )
                }
            },
    ) {
        val bars = data.bars.visibleIn(from, viewport.topMillis)
        drawGutter(viewport, layout, zone, timeFormat, dateFormat, measurer, colors.onSurfaceVariant, colors.outlineVariant, colors.primary)
        bars.forEach { drawBar(it, viewport, layout, dark, Color(ActivityColors.surface(dark))) }
        data.marks.visibleMarks(from, viewport.topMillis).forEach { drawMark(it, viewport, layout, dark) }
        selectedMillis?.let {
            val y = viewport.yOf(it, size.height.toFloat())
            drawLine(colors.primary, Offset(layout.gutterPx, y), Offset(layout.widthPx, y), strokeWidth = 1.dp.toPx())
        }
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

private fun DrawScope.drawGutter(
    viewport: TimelineViewport,
    layout: TimelineLayout,
    zone: ZoneId,
    timeFormat: DateTimeFormatter,
    dateFormat: DateTimeFormatter,
    measurer: TextMeasurer,
    labelColor: Color,
    tickColor: Color,
    ruleColor: Color,
) {
    val height = size.height
    val from = viewport.topMillis - viewport.spanMillis
    val label = TextStyle(fontSize = 10.sp, color = labelColor)

    ticks(from, viewport.topMillis, tickStepMinutes(viewport.spanMillis, height, TICK_MIN_GAP.toPx()), zone).forEach { tick ->
        val y = viewport.yOf(tick.timeMillis, height)
        val length = (if (tick.isHour) 8.dp else 4.dp).toPx()
        drawLine(tickColor, Offset(layout.gutterPx - length, y), Offset(layout.gutterPx, y), strokeWidth = 1.dp.toPx())
        val text = measurer.measure(timeFormat.format(Instant.ofEpochMilli(tick.timeMillis)), label.copy(fontSize = if (tick.isHour) 10.sp else 9.sp))
        drawText(text, topLeft = Offset(2.dp.toPx(), y - text.size.height / 2f))
    }
    dayBoundaries(from, viewport.topMillis, zone).forEach { day ->
        val y = viewport.yOf(day.timeMillis, height)
        drawLine(ruleColor, Offset(0f, y), Offset(layout.widthPx, y), strokeWidth = 1.dp.toPx())
        val text = measurer.measure(dateFormat.format(day.date), label.copy(color = ruleColor))
        drawText(text, topLeft = Offset(layout.gutterPx + 4.dp.toPx(), y + 2.dp.toPx()))
    }
}

/** One estimate's stacked bar; Unknown is a surface fill with a grey outline and a 45° hatch, since white would vanish on a light surface. */
private fun DrawScope.drawBar(bar: EstimateBar, viewport: TimelineViewport, layout: TimelineLayout, dark: Boolean, surface: Color) {
    val top = viewport.yOf(bar.endMillis, size.height)
    val bottom = viewport.yOf(bar.startMillis, size.height)
    val barHeight = maxOf(bottom - top, 1f)
    val left = layout.activityStartPx
    val width = layout.trackStartPx - left - TRACK_GAP.toPx()
    val gap = SEGMENT_GAP_PX
    bar.segments.forEach { segment ->
        val x0 = left + segment.from * width
        val x1 = left + segment.to * width - if (segment.to < 1f) gap else 0f
        if (x1 <= x0) return@forEach
        val origin = Offset(x0, top)
        val extent = Size(x1 - x0, barHeight)
        if (segment.activityClass == ActivityClass.UNKNOWN) {
            drawUnknown(origin, extent, surface)
        } else {
            drawRect(Color(ActivityColors.fill(segment.activityClass, dark)), origin, extent)
        }
    }
}

private fun DrawScope.drawUnknown(origin: Offset, extent: Size, surface: Color) {
    val grey = Color(ActivityColors.unknownRing())
    drawRect(surface, origin, extent)
    clipRect(origin.x, origin.y, origin.x + extent.width, origin.y + extent.height) {
        val step = HATCH_STEP.toPx()
        var x = origin.x - extent.height
        while (x < origin.x + extent.width) {
            drawLine(grey, Offset(x, origin.y + extent.height), Offset(x + extent.height, origin.y), strokeWidth = 1.dp.toPx())
            x += step
        }
    }
    drawRect(grey, origin, extent, style = Stroke(1.dp.toPx()))
}

/** A stationary period is a grey band; a loc is a thin tick in its class colour, or a hollow ring when its class is Unknown. */
private fun DrawScope.drawMark(mark: TrackMark, viewport: TimelineViewport, layout: TimelineLayout, dark: Boolean) {
    val centerX = layout.trackStartPx + layout.trackPx / 2
    val bottom = viewport.yOf(mark.startMillis, size.height)
    when (mark.point) {
        is TrackPoint.Stationary -> {
            val top = viewport.yOf(mark.endMillis, size.height)
            val bandHeight = maxOf(bottom - top, MIN_BAND.toPx())
            drawRect(
                Color(ActivityColors.fill(ActivityClass.STILL, dark)),
                Offset(layout.trackStartPx + BAND_INSET.toPx(), bottom - bandHeight),
                Size(layout.trackPx - 2 * BAND_INSET.toPx(), bandHeight),
            )
        }
        is TrackPoint.Single ->
            if (mark.activityClass == ActivityClass.UNKNOWN) {
                drawCircle(Color(ActivityColors.unknownRing()), TICK_RING_RADIUS.toPx(), Offset(centerX, bottom), style = Stroke(1.5.dp.toPx()))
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

/** What the tap found: the time, Google's estimate there with every confidence, and the stop or loc; *Show on map* needs a stop or loc. */
@Composable
private fun HitCard(hit: TimelineHit, onShowOnMap: (MapFocus) -> Unit, modifier: Modifier = Modifier) {
    val dateTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault())
    Card(modifier) {
        Column(Modifier.padding(16.dp)) {
            val mark = hit.mark
            val time = Instant.ofEpochMilli(mark?.startMillis ?: hit.timeMillis)
            Text(dateTime.format(time), style = MaterialTheme.typography.bodyLarge)
            if (hit.estimate == null && mark == null) {
                Text(stringResource(R.string.timeline_card_no_data), style = MaterialTheme.typography.bodyMedium)
            }
            hit.estimate?.let { estimate ->
                Text(stringResource(R.string.timeline_card_activity), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelMedium)
                estimate.confidenceTexts().ifEmpty { listOf(stringResource(R.string.activity_class_unknown)) }.forEach {
                    Text(it, style = MaterialTheme.typography.bodyMedium)
                }
            }
            mark?.let {
                when (val point = it.point) {
                    is TrackPoint.Single -> Text(stringResource(R.string.map_fix_time, dateTime.format(point.time)), style = MaterialTheme.typography.bodyMedium)
                    is TrackPoint.Stationary -> {
                        Text(
                            stringResource(R.string.map_period_time, dateTime.format(point.time), dateTime.format(point.endTime)),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(stringResource(R.string.map_period_fixes, point.fixCount), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Text(stringResource(R.string.map_activity_class, stringResource(it.activityClass.label())), style = MaterialTheme.typography.bodyMedium)
            }
            val focus = hit.mapFocus()
            FilledTonalButton(onClick = { focus?.let(onShowOnMap) }, enabled = focus != null, modifier = Modifier.padding(top = 8.dp)) {
                Text(stringResource(R.string.timeline_show_on_map))
            }
        }
    }
}

private const val MILLIS_PER_MINUTE = 60_000L
private val GUTTER_WIDTH = 48.dp
private val TRACK_WIDTH = 24.dp
private val TRACK_GAP = 8.dp
private val HIT_RADIUS = 24.dp
private val TICK_MIN_GAP = 40.dp
/** The surface-coloured gap between the segments of a bar: 2 px, whatever the density. */
private const val SEGMENT_GAP_PX = 2f
private val HATCH_STEP = 6.dp
private val MIN_BAND = 3.dp
private val BAND_INSET = 4.dp
private val TICK_HALF_WIDTH = 7.dp
private val TICK_RING_RADIUS = 4.dp
