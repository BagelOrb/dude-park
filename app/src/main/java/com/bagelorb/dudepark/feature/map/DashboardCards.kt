package com.bagelorb.dudepark.feature.map

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.ParkingMark
import java.time.Duration
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The card for a tapped parking pin, with *Delete* unless the data is read-only. */
@Composable
fun ParkingCard(mark: ParkingMark, time: String, readOnly: Boolean, onDelete: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.map_parking_title, time), style = MaterialTheme.typography.bodyLarge)
            mark.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Row {
                if (!readOnly) TextButton(onClick = onDelete) { Text(stringResource(R.string.map_parking_delete)) }
                TextButton(onClick = onClose) { Text(stringResource(R.string.selection_close)) }
            }
        }
    }
}

/** Every stored column of a loc, its activity estimate and its neighbours. */
@Composable
fun InspectDialog(inspection: LocInspection, onClose: () -> Unit) {
    val loc = inspection.loc
    val time = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())
    val none = stringResource(R.string.map_inspect_none)

    @Composable
    fun metres(value: Float?) = value?.let { stringResource(R.string.map_inspect_metres, it.toDouble()) } ?: none

    @Composable
    fun neighbour(title: Int, meters: Double?, duration: Duration?): String =
        stringResource(title, if (meters == null || duration == null) none else stringResource(R.string.map_inspect_neighbour, meters, seconds(duration)))

    val lines = buildList {
        add(stringResource(R.string.map_inspect_time, time.format(loc.time)))
        add(stringResource(R.string.map_inspect_position, String.format(Locale.ROOT, "%.6f, %.6f", loc.latitude, loc.longitude)))
        add(stringResource(R.string.map_inspect_accuracy, metres(loc.accuracyMeters)))
        add(stringResource(R.string.map_inspect_altitude, loc.altitudeMeters?.let { String.format(Locale.ROOT, "%.1f m", it) } ?: none))
        add(stringResource(R.string.map_inspect_speed, loc.speedMetersPerSecond?.let { String.format(Locale.ROOT, "%.1f m/s", it) } ?: none))
        add(stringResource(R.string.map_inspect_bearing, loc.bearingDegrees?.let { String.format(Locale.ROOT, "%.0f°", it) } ?: none))
        add(stringResource(R.string.map_inspect_provider, loc.provider))
        val estimate = inspection.estimate
        if (estimate == null) {
            add(stringResource(R.string.map_inspect_estimate, none))
        } else {
            add(stringResource(R.string.map_inspect_estimate, estimate.confidences.entries.sortedByDescending { it.value }.joinToString { "${it.key} ${it.value} %" }))
            add(stringResource(R.string.map_inspect_estimate_age, seconds(inspection.estimateAge ?: Duration.ZERO)))
        }
        add(neighbour(R.string.map_inspect_previous, inspection.previousMeters, inspection.sincePrevious))
        add(neighbour(R.string.map_inspect_next, inspection.nextMeters, inspection.untilNext))
    }
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.selection_close)) } },
        title = { Text(stringResource(R.string.map_inspect)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall) } } },
    )
}

private fun seconds(duration: Duration): Long = duration.seconds
