package com.bagelorb.dudepark.core.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.settings.TimeFilter
import java.time.LocalDate
import java.util.Formatter

/**
 * The time range chips (Today, Last 24 hours, Last 7 days, All, Custom…) with the date-range picker behind Custom…; shared by the map's
 * Filters sheet and the Timeline, which show the same `map.timeRange` setting.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimeRangeChips(filter: TimeFilter, today: () -> LocalDate, onChange: (TimeFilter) -> Unit, modifier: Modifier = Modifier) {
    var showDatePicker by remember { mutableStateOf(false) }
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TIME_PRESETS.forEach { (preset, label) ->
            FilterChip(selected = filter == preset, onClick = { onChange(preset) }, label = { Text(stringResource(label)) })
        }
        FilterChip(
            selected = filter is TimeFilter.Custom,
            onClick = { showDatePicker = true },
            label = { Text(if (filter is TimeFilter.Custom) timeFilterShortLabel(filter) else stringResource(R.string.map_time_custom)) },
        )
    }
    if (showDatePicker) {
        CustomRangeDialog(
            initial = filter as? TimeFilter.Custom,
            today = today(),
            onConfirm = {
                onChange(it)
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false },
        )
    }
}

/** The short name of a time filter for the Filters button; a custom range as a localized short date range (one date when it is one day). */
@Composable
fun timeFilterShortLabel(filter: TimeFilter): String = when (filter) {
    TimeFilter.Today -> stringResource(R.string.map_time_today_short)
    TimeFilter.Last24Hours -> stringResource(R.string.map_time_last_24_hours_short)
    TimeFilter.Last7Days -> stringResource(R.string.map_time_last_7_days_short)
    TimeFilter.All -> stringResource(R.string.map_time_all_short)
    is TimeFilter.Custom -> DateUtils.formatDateRange(
        LocalContext.current,
        Formatter(),
        filter.first.toUtcMillis(),
        filter.last.toUtcMillis(),
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH,
        "UTC",
    ).toString()
}

