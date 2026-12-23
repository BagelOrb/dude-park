package com.bagelorb.dudepark.feature.timeline

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.ui.ActivityColors
import com.bagelorb.dudepark.core.ui.ActivityLegend
import com.bagelorb.dudepark.core.ui.TimeRangeChips
import com.bagelorb.dudepark.core.ui.label
import com.bagelorb.dudepark.core.ui.toUtcDate
import com.bagelorb.dudepark.core.ui.toUtcMillis
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * The day at the top of the screen: its date, stops and distance, and the detected and labelled time per class. Always one line each and
 * both bars, so that its height, and with it the lanes', doesn't change while scrolling across days. [day] is null until known.
 */
@Composable
internal fun DayHeader(day: DaySummary?, dark: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Text(
            day?.let { dayTitle(it) }.orEmpty(),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        ClassBar(R.string.timeline_detected, day?.detected, dark)
        ClassBar(R.string.timeline_labelled, day?.labelled?.mapKeys { it.key.activityClass }, dark)
    }
}

@Composable
private fun dayTitle(day: DaySummary): String {
    val date = remember(day.date) { DATE_FORMAT.format(day.date) }
    val distance = if (day.distanceMeters < 1000) {
        stringResource(R.string.timeline_distance_m, day.distanceMeters.toInt())
    } else {
        stringResource(R.string.timeline_distance_km, String.format(Locale.getDefault(), "%.1f", day.distanceMeters / 1000))
    }
    return stringResource(R.string.timeline_day_title, date, pluralStringResource(R.plurals.timeline_stops, day.stops, day.stops), distance)
}

/** A thin stacked bar of the time per class, in the classes' order, and under it the hours of each. */
@Composable
private fun ClassBar(title: Int, known: Map<ActivityClass, Long>?, dark: Boolean) {
    val millis = known.orEmpty()
    val shown = ActivityClass.entries.filter { (millis[it] ?: 0L) > 0L }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp).height(8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        shown.forEach { activityClass ->
            val color =
                if (activityClass == ActivityClass.UNKNOWN) ActivityColors.unknownRing() else ActivityColors.fill(activityClass, dark)
            val alpha = if (activityClass == ActivityClass.UNKNOWN) UNKNOWN_ALPHA else 1f
            Box(Modifier.weight(millis.getValue(activityClass).toFloat()).fillMaxHeight().background(Color(color).copy(alpha = alpha)))
        }
    }
    val parts = shown.map {
        val hours = String.format(Locale.getDefault(), "%.1f", millis.getValue(it) / MILLIS_PER_HOUR)
        stringResource(R.string.timeline_class_hours, stringResource(it.label()), hours)
    }
    val text = if (parts.isEmpty()) stringResource(R.string.timeline_nothing) else parts.joinToString(" · ")
    Text(
        if (known == null) "" else stringResource(title, text),
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * Above the lanes: the range chips, the legend, the day and the navigation chips. It scrolls only when [modifier] gives it too
 * little height, on a short screen (landscape), so the lanes keep a usable height.
 */
@Composable
internal fun TimelineHeader(state: TimelineUiState, viewModel: TimelineViewModel, dark: Boolean, modifier: Modifier = Modifier) {
    val navigation = remember(viewModel) {
        NavigationActions(
            onNow = viewModel::goToNow,
            onPreviousDay = viewModel::previousDay,
            onNextDay = viewModel::nextDay,
            onDay = viewModel::goToDay,
            onSpan = viewModel::setSpan,
            onDisagreement = viewModel::jumpToDisagreement,
        )
    }
    Column(modifier.verticalScroll(rememberScrollState())) {
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            TimeRangeChips(state.filter, viewModel::today, viewModel::setTimeFilter, Modifier.padding(horizontal = 16.dp))
        }
        ActivityLegend(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), dark = dark)
        if (!state.activityPermissionGranted) {
            Text(
                stringResource(R.string.home_activity_no_permission),
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        DayHeader(state.day, dark, Modifier.padding(horizontal = 16.dp))
        NavigationChips(state, viewModel::today, navigation)
    }
}

/** What the chips under the day header do. */
internal class NavigationActions(
    val onNow: () -> Unit,
    val onPreviousDay: () -> Unit,
    val onNextDay: () -> Unit,
    val onDay: (LocalDate) -> Unit,
    val onSpan: (Long) -> Unit,
    val onDisagreement: (older: Boolean) -> Unit,
)

/** Now, the previous and next day, a date; the zoom levels; and the jumps between disagreements. */
@Composable
internal fun NavigationChips(state: TimelineUiState, today: () -> LocalDate, actions: NavigationActions, modifier: Modifier = Modifier) {
    var picking by remember { mutableStateOf(false) }
    Row(modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistChip(onClick = actions.onNow, label = { Text(stringResource(R.string.timeline_now)) })
        AssistChip(
            onClick = actions.onPreviousDay,
            enabled = state.canGoToPreviousDay,
            label = { Text(stringResource(R.string.timeline_previous_day)) },
        )
        AssistChip(
            onClick = actions.onNextDay,
            enabled = state.canGoToNextDay,
            label = { Text(stringResource(R.string.timeline_next_day)) },
        )
        AssistChip(onClick = { picking = true }, label = { Text(stringResource(R.string.timeline_date)) })
        ZOOM_HOURS.forEach { hours ->
            val span = hours * MILLIS_PER_HOUR.toLong()
            FilterChip(
                selected = state.viewport.spanMillis == span,
                onClick = { actions.onSpan(span) },
                label = { Text(stringResource(R.string.timeline_zoom, hours)) },
            )
        }
        val any = state.disagreements.isNotEmpty()
        AssistChip(
            onClick = { actions.onDisagreement(false) },
            enabled = any,
            label = { Text(stringResource(R.string.timeline_newer_difference)) },
        )
        AssistChip(
            onClick = { actions.onDisagreement(true) },
            enabled = any,
            label = { Text(stringResource(R.string.timeline_older_difference)) },
        )
    }
    if (picking) {
        val first = state.data?.oldestMillis?.let { Instant.ofEpochMilli(it).atZone(state.zone).toLocalDate() } ?: today()
        DayDialog(
            initial = state.day?.date ?: today(),
            first = first,
            last = today(),
            onConfirm = {
                actions.onDay(it)
                picking = false
            },
            onDismiss = { picking = false },
        )
    }
}

/** One day of the data's days can be picked. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayDialog(initial: LocalDate, first: LocalDate, last: LocalDate, onConfirm: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.coerceIn(first, last).toUtcMillis(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis.toUtcDate() in first..last

            override fun isSelectableYear(year: Int) = year in first.year..last.year
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            val picked = state.selectedDateMillis?.toUtcDate()
            TextButton(onClick = { picked?.let(onConfirm) }, enabled = picked != null) { Text(stringResource(R.string.map_time_custom_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.map_time_custom_cancel)) } },
    ) {
        DatePicker(state)
    }
}

/** The names of the lanes, each at its lane's left edge. */
@Composable
internal fun LaneHeadings(modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val layout = with(density) { lanesFor(constraints.maxWidth.toFloat()) }
        listOf(
            layout.activity to R.string.timeline_column_activity,
            layout.detection to R.string.timeline_column_detection,
            layout.labels to R.string.timeline_column_labels,
            layout.speed to R.string.timeline_column_speed,
        ).forEach { (lane, name) ->
            with(density) {
                // The detection lane is narrower than its name, which ends at the lane's right edge and may run into the Activity lane.
                val alignEnd = lane == layout.detection
                val width = if (alignEnd) MIN_HEADING_WIDTH else lane.widthPx.toDp()
                Text(
                    stringResource(name),
                    Modifier.offset(x = if (alignEnd) lane.endPx.toDp() - width else lane.startPx.toDp()).width(width),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
private val ZOOM_HOURS = listOf(1, 6, 24)
private const val MILLIS_PER_HOUR = 3_600_000.0
private const val UNKNOWN_ALPHA = 0.4f
private val MIN_HEADING_WIDTH = 56.dp
