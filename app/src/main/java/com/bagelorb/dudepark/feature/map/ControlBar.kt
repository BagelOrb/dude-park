package com.bagelorb.dudepark.feature.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.selection.Selection

/** What the control bar does. */
class ControlActions(
    val onTogglePlay: () -> Unit,
    val onSpeed: (PlaybackSpeed) -> Unit,
    val onFollow: () -> Unit,
    val onNavigate: (NavTarget, forward: Boolean) -> Unit,
    val onPlayhead: (Long) -> Unit,
    val onSelect: (Selection) -> Unit,
)

/** Playback: while [playing], a step per frame up to [endMillis]. */
@Composable
fun PlaybackTicker(playing: Boolean, endMillis: Long?, onAdvance: (elapsedMillis: Long, endMillis: Long) -> Unit) {
    LaunchedEffect(playing, endMillis) {
        if (!playing) return@LaunchedEffect
        val end = endMillis ?: return@LaunchedEffect
        var last = withFrameMillis { it }
        while (true) {
            withFrameMillis {
                onAdvance(it - last, end)
                last = it
            }
        }
    }
}

/**
 * The bar under the map: play and speed, *Follow* (while tracking and panned away), previous and next stop, disagreement and
 * label, and the scrubber over [startMillis] to [endMillis] with the playhead and the selection's handles.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ControlBar(
    startMillis: Long,
    endMillis: Long,
    controls: MapControls,
    tracking: Boolean,
    timeText: (Long) -> String,
    actions: ControlActions,
    modifier: Modifier = Modifier,
) {
    Surface(modifier.fillMaxWidth(), tonalElevation = 2.dp) {
        Column(Modifier.padding(horizontal = 8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                val play = stringResource(if (controls.playing) R.string.map_pause else R.string.map_play)
                TextButton(onClick = actions.onTogglePlay, modifier = Modifier.semantics { contentDescription = play }) {
                    Text(if (controls.playing) "❚❚" else "▶")
                }
                TextButton(
                    onClick = {
                        val next = PlaybackSpeed.entries[(controls.speed.ordinal + 1) % PlaybackSpeed.entries.size]
                        actions.onSpeed(next)
                    },
                ) {
                    Text(stringResource(R.string.map_speed, controls.speed.factor))
                }
                // Its place is kept when there is nothing to follow: a row added here would resize the map, maybe in mid-pan.
                val canFollow = tracking && !controls.following
                TextButton(
                    onClick = actions.onFollow,
                    enabled = canFollow,
                    modifier = if (canFollow) Modifier else Modifier.alpha(0f).clearAndSetSemantics {},
                ) { Text(stringResource(R.string.map_follow)) }
                NavButtons(NavTarget.STOP, R.string.map_nav_stop, actions.onNavigate)
                NavButtons(NavTarget.DISAGREEMENT, R.string.map_nav_disagreement, actions.onNavigate)
                NavButtons(NavTarget.LABEL, R.string.map_nav_label, actions.onNavigate)
            }
            Text(timeText(controls.playheadMillis ?: endMillis), style = MaterialTheme.typography.labelMedium)
            Scrubber(startMillis, endMillis, controls, actions, Modifier.fillMaxWidth().height(40.dp))
        }
    }
}

@Composable
private fun NavButtons(target: NavTarget, name: Int, onNavigate: (NavTarget, Boolean) -> Unit) {
    val label = stringResource(name)
    val previous = stringResource(R.string.map_nav_previous, label)
    val next = stringResource(R.string.map_nav_next, label)
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { onNavigate(target, false) }, modifier = Modifier.semantics { contentDescription = previous }) { Text("‹") }
        Text(label, style = MaterialTheme.typography.labelMedium)
        TextButton(onClick = { onNavigate(target, true) }, modifier = Modifier.semantics { contentDescription = next }) { Text("›") }
    }
}

/** A slim range bar: the playhead on and above it, the two selection handles under it. */
@Composable
private fun Scrubber(startMillis: Long, endMillis: Long, controls: MapControls, actions: ControlActions, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val insetPx = with(density) { HANDLE_RADIUS.toPx() + 4.dp.toPx() }
    val barY = with(density) { BAR_Y.toPx() }
    val touchPx = with(density) { TOUCH.toPx() }
    val currentSelection by rememberUpdatedState(controls.selection)
    val currentActions by rememberUpdatedState(actions)
    // Read at the time of the touch: a new loc extends the range, and must not restart (and drop) a drag.
    val currentStart by rememberUpdatedState(startMillis)
    val currentEnd by rememberUpdatedState(endMillis)
    val colors = MaterialTheme.colorScheme
    val description = stringResource(R.string.map_scrubber_description)
    Canvas(
        modifier
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val geometry = ScrubberGeometry(currentStart, currentEnd, size.width.toFloat(), insetPx)
                    val drag = scrubberDrag(down.position.x, down.position.y, barY, geometry, currentSelection, touchPx)
                    scrub(down, drag, geometry, currentSelection) { currentActions }
                }
            },
    ) {
        drawScrubber(ScrubberGeometry(startMillis, endMillis, size.width, insetPx), controls, colors, barY)
    }
}

/** Follows the finger [down] until it lifts, moving what it took hold of. [selection] is the one at the time of the touch. */
private suspend fun AwaitPointerEventScope.scrub(
    down: PointerInputChange,
    drag: ScrubberDrag,
    geometry: ScrubberGeometry,
    selection: Selection?,
    actions: () -> ControlActions,
) {
    // The handle that isn't dragged stays where it was when the finger went down.
    val fixedEnd = when (drag) {
        ScrubberDrag.START_HANDLE -> selection?.endMillis ?: geometry.endMillis
        ScrubberDrag.END_HANDLE -> selection?.startMillis ?: geometry.startMillis
        ScrubberDrag.PLAYHEAD -> 0L
    }
    fun apply(x: Float) {
        val time = geometry.time(x)
        if (drag == ScrubberDrag.PLAYHEAD) {
            actions().onPlayhead(time)
        } else {
            actions().onSelect(rangeSelection(time, fixedEnd))
        }
    }
    apply(down.position.x)
    down.consume()
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }?.takeIf { it.pressed } ?: break
        apply(change.position.x)
        change.consume()
    }
}

private fun DrawScope.drawScrubber(geometry: ScrubberGeometry, controls: MapControls, colors: ColorScheme, barY: Float) {
    val insetPx = geometry.insetPx
    val selection = controls.selection
    drawLine(colors.outlineVariant, Offset(insetPx, barY), Offset(size.width - insetPx, barY), 4.dp.toPx())
    if (selection != null) {
        val start = Offset(geometry.x(selection.startMillis), barY)
        val end = Offset(geometry.x(selection.endMillis), barY)
        drawLine(colors.primary, start, end, 6.dp.toPx())
    }
    val handleY = barY + HANDLE_DROP.toPx()
    listOf(selection?.startMillis ?: geometry.startMillis, selection?.endMillis ?: geometry.endMillis).forEach {
        drawCircle(if (selection == null) colors.outline else colors.primary, HANDLE_RADIUS.toPx(), Offset(geometry.x(it), handleY))
    }
    val head = geometry.x(controls.playheadMillis ?: geometry.endMillis)
    drawLine(colors.onSurface, Offset(head, 0f), Offset(head, barY + 4.dp.toPx()), 2.dp.toPx())
    drawCircle(colors.onSurface, 5.dp.toPx(), Offset(head, barY))
}

private val BAR_Y = 12.dp
private val HANDLE_DROP = 16.dp
private val HANDLE_RADIUS = 7.dp
private val TOUCH = 24.dp
