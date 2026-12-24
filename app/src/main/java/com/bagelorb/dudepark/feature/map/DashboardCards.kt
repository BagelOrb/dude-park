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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.ui.label
import com.bagelorb.dudepark.core.ui.mostLikelyText
import com.bagelorb.dudepark.domain.classification.ClassScores
import com.bagelorb.dudepark.domain.detection.classConfidences
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The card for a tapped point: a loc's time, or a stationary period's span and loc count; accuracy and the activity estimate
 * at its (start) time.
 */
@Composable
fun TapCard(point: MapPoint, onInspect: () -> Unit, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(16.dp)) {
            val period = point.period
            if (period == null) {
                Text(stringResource(R.string.map_loc_time, TIME_FORMAT.format(point.time)), style = MaterialTheme.typography.bodyLarge)
            } else {
                Text(
                    stringResource(R.string.map_period_time, TIME_FORMAT.format(point.time), TIME_FORMAT.format(period.endTime)),
                    style = MaterialTheme.typography.bodyLarge,
                )
                val locs = stringResource(R.string.map_period_locs, period.locCount)
                val text = if (period.outlierCount > 0) {
                    stringResource(
                        R.string.map_period_locs_with_outliers,
                        locs,
                        pluralStringResource(R.plurals.map_period_outliers, period.outlierCount, period.outlierCount),
                    )
                } else {
                    locs
                }
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
            val accuracy = point.accuracyMeters
                ?.let { stringResource(R.string.gps_accuracy, it) }
                ?: stringResource(R.string.gps_accuracy_unknown)
            Text(stringResource(R.string.map_inspect_accuracy, accuracy), style = MaterialTheme.typography.bodyMedium)
            val activityClass = stringResource(point.activityClass.label())
            Text(stringResource(R.string.map_activity_class, activityClass), style = MaterialTheme.typography.bodyMedium)
            point.activity?.mostLikelyText()?.let {
                val label = if (period == null) R.string.map_loc_activity else R.string.map_period_activity
                Text(stringResource(label, it), style = MaterialTheme.typography.bodyMedium)
            }
            if (period == null) TextButton(onClick = onInspect) { Text(stringResource(R.string.map_inspect)) }
        }
    }
}

/** The card for a tapped parking pin, with *Delete* unless the data is read-only. */
@Composable
fun ParkingCard(
    mark: ParkingMark,
    time: String,
    readOnly: Boolean,
    onDelete: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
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

/** The card for a tapped park pin. */
@Composable
fun ParkPinCard(pin: ParkPin, time: String, onDelete: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val title = when (pin.transport) {
        Transport.VEHICLE -> R.string.map_pin_vehicle
        Transport.BICYCLE -> R.string.map_pin_bicycle
    }
    Card(modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(title, time), style = MaterialTheme.typography.bodyLarge)
            Row {
                TextButton(onClick = onDelete) { Text(stringResource(R.string.map_pin_delete)) }
                TextButton(onClick = onClose) { Text(stringResource(R.string.selection_close)) }
            }
        }
    }
}

/** Every stored column of a loc, its activity estimate, what the classification makes of it and its neighbours. */
@Composable
fun InspectDialog(inspection: LocInspection, onClose: () -> Unit) {
    val none = stringResource(R.string.map_inspect_none)
    val lines = locLines(inspection.loc, none) + estimateLines(inspection, none) +
        inspection.activity?.let { activityLines(it) }.orEmpty() + neighbourLines(inspection, none)
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.selection_close)) } },
        title = { Text(stringResource(R.string.map_inspect)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        },
    )
}

/** The stored columns; [none] stands for a value the loc doesn't have. */
@Composable
private fun locLines(loc: Loc, none: String): List<String> {
    val time = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())
    val accuracy = loc.accuracyMeters?.let { stringResource(R.string.map_inspect_metres, it.toDouble()) } ?: none
    return listOf(
        stringResource(R.string.map_inspect_time, time.format(loc.time)),
        stringResource(R.string.map_inspect_position, String.format(Locale.ROOT, "%.6f, %.6f", loc.latitude, loc.longitude)),
        stringResource(R.string.map_inspect_accuracy, accuracy),
        stringResource(R.string.map_inspect_altitude, measure("%.1f m", loc.altitudeMeters, none)),
        stringResource(R.string.map_inspect_speed, speed(loc, none)),
        stringResource(R.string.map_inspect_bearing, measure("%.0f°", loc.bearingDegrees, none)),
        stringResource(R.string.map_inspect_provider, loc.provider),
    )
}

/** The speed, with how far it can be off when the loc says so. */
private fun speed(loc: Loc, none: String): String {
    val speed = measure("%.1f m/s", loc.speedMetersPerSecond, none)
    val accuracy = loc.extra?.speedAccuracyMetersPerSecond
    return if (loc.speedMetersPerSecond == null || accuracy == null) speed else "$speed (± ${measure("%.1f m/s", accuracy, none)})"
}

private fun measure(format: String, value: Number?, none: String): String = value?.let { String.format(Locale.ROOT, format, it) } ?: none

@Composable
private fun estimateLines(inspection: LocInspection, none: String): List<String> {
    val estimate = inspection.estimate ?: return listOf(stringResource(R.string.map_inspect_estimate, none))
    val shown = estimate.classConfidences()
    if (shown.isEmpty()) return emptyList()
    return listOf(
        stringResource(R.string.map_inspect_estimate, shown.joinToString { "${it.first} ${it.second} %" }),
        stringResource(R.string.map_inspect_estimate_age, seconds(inspection.estimateAge ?: Duration.ZERO)),
    )
}

/** The loc's class, its activity period and the shares each kind of evidence gives by itself; a kind without evidence is left out. */
@Composable
private fun activityLines(activity: LocActivity): List<String> {
    val period = activity.period?.let {
        stringResource(
            R.string.map_inspect_period,
            stringResource(it.activityClass.label()),
            TIME_FORMAT.format(Instant.ofEpochMilli(it.startMillis)),
            TIME_FORMAT.format(Instant.ofEpochMilli(it.endMillis)),
        )
    }
    return listOfNotNull(
        stringResource(R.string.map_activity_class, stringResource(activity.activityClass.label())),
        period,
        activity.evidence.speed?.let { stringResource(R.string.map_inspect_by_speed, shares(it)) },
        activity.evidence.way?.let { stringResource(R.string.map_inspect_by_way, shares(it)) },
        activity.evidence.estimate?.let { stringResource(R.string.map_inspect_by_estimate, shares(it)) },
    )
}

/** "Vehicle 3 % · Bicycle 90 % · …", a share per class. */
@Composable
private fun shares(scores: ClassScores): String {
    val shares = scores.shares()
    val parts = ActivityClass.entries.map {
        stringResource(R.string.map_inspect_share, stringResource(it.label()), (shares.getValue(it) * PERCENT).roundToInt())
    }
    return parts.joinToString(" · ")
}

private const val PERCENT = 100

@Composable
private fun neighbourLines(inspection: LocInspection, none: String): List<String> = listOf(
    neighbourLine(R.string.map_inspect_previous, inspection.previousMeters, inspection.sincePrevious, none),
    neighbourLine(R.string.map_inspect_next, inspection.nextMeters, inspection.untilNext, none),
)

@Composable
private fun neighbourLine(title: Int, meters: Double?, duration: Duration?, none: String): String {
    val detail =
        if (meters == null || duration == null) none else stringResource(R.string.map_inspect_neighbour, meters, seconds(duration))
    return stringResource(title, detail)
}

private fun seconds(duration: Duration): Long = duration.seconds

/** A time of day or date and time on the map's cards and control bar. */
internal val TIME_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault())
