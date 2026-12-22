package com.bagelorb.dudepark.feature.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.ui.formatNumber
import com.bagelorb.dudepark.core.ui.label
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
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
    var drag by remember { mutableStateOf<DragState?>(null) }
    val current by rememberUpdatedState(state)
    val currentData by rememberUpdatedState(data)
    val currentActions by rememberUpdatedState(actions)
    val zone = state.zone
    val layout = with(density) { lanesFor(size.width.toFloat()) }
    val currentLayout by rememberUpdatedState(layout)

    val gestures = remember {
        GestureSource(
            state = { current },
            data = { currentData },
            actions = { currentActions },
            layout = { currentLayout },
            heightPx = { size.height.toFloat() },
            onDrag = { drag = it },
        )
    }
    val motion = rememberCanvasMotion(gestures)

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
            .timelineGestures(gestures, motion),
    ) {
        // Built here, so that the drag is still read while drawing only.
        val frame = TimelineFrame(viewport, layout, dark, colors, texts, strokes, classNames, maxSpeedText)
        drawTimeline(frame, state, data, drag)
    }
}

/**
 * "Timeline 14:00–16:00, mostly Vehicle": the span on screen and the class most of it is in; recomputed only when the span's
 * minutes change.
 */
@Composable
private fun timelineSummary(viewport: TimelineViewport, data: TimelineData, time: DateTimeFormatter): String {
    val topMinute = viewport.topMillis / MILLIS_PER_MINUTE
    val startMinute = (viewport.topMillis - viewport.spanMillis) / MILLIS_PER_MINUTE
    val (span, activityClass) = remember(data, startMinute, topMinute, viewport.spanMillis, time) {
        val start = time.format(Instant.ofEpochMilli(viewport.topMillis - viewport.spanMillis))
        val range = start to time.format(Instant.ofEpochMilli(viewport.topMillis))
        range to visibleSummary(viewport, data.bars, data.estimateMaxAge)
    }
    return if (activityClass == null) {
        stringResource(R.string.timeline_summary_empty, span.first, span.second)
    } else {
        stringResource(R.string.timeline_summary, span.first, span.second, stringResource(activityClass.label()))
    }
}

private const val MILLIS_PER_MINUTE = 60_000L
private const val KMH_PER_MPS = 3.6f
