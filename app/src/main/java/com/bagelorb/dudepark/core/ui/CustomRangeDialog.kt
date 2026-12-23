package com.bagelorb.dudepark.core.ui

import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.TimeFilter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * The date-range picker of the map's time filter, shared with the export dialog; confirming needs both days. Days after today can't be
 * picked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomRangeDialog(initial: TimeFilter.Custom?, today: LocalDate, onConfirm: (TimeFilter.Custom) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initial?.first?.toUtcMillis(),
        initialSelectedEndDateMillis = initial?.last?.toUtcMillis(),
        selectableDates = object : SelectableDates {
            // The picker works in UTC midnights: convert to the calendar day, then compare with today in the device zone.
            override fun isSelectableDate(utcTimeMillis: Long) = !utcTimeMillis.toUtcDate().isAfter(today)

            override fun isSelectableYear(year: Int) = year <= today.year
        },
    )
    val first = state.selectedStartDateMillis?.toUtcDate()
    val last = state.selectedEndDateMillis?.toUtcDate()
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { if (first != null && last != null) onConfirm(TimeFilter.Custom(first, last)) },
                enabled = first != null && last != null,
            ) {
                Text(stringResource(R.string.map_time_custom_ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.map_time_custom_cancel)) } },
    ) {
        DateRangePicker(state, Modifier.weight(1f, fill = false))
    }
}

fun Long.toUtcDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

fun LocalDate.toUtcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

/** The quick picks of a time range, with their names. */
val TIME_PRESETS = listOf(
    TimeFilter.Today to R.string.map_time_today,
    TimeFilter.Last24Hours to R.string.map_time_last_24_hours,
    TimeFilter.Last7Days to R.string.map_time_last_7_days,
    TimeFilter.All to R.string.map_time_all,
)
