package com.bagelorb.dudepark.feature.map

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.ui.ActivityClass
import com.bagelorb.dudepark.core.ui.formatNumber
import com.bagelorb.dudepark.core.ui.label
import com.bagelorb.dudepark.domain.labels.AgreementResult
import com.bagelorb.dudepark.domain.labels.Detected
import kotlin.math.roundToLong

/** The collapsible card at the top right: the agreement, and when expanded the hours and counts. Tapping it opens the confusion matrix. */
@Composable
fun AgreementCard(values: AgreementCardValues, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var showMatrix by rememberSaveable { mutableStateOf(false) }
    val percent = values.percent
    val headline = when {
        percent == null -> stringResource(R.string.map_agreement_none)
        values.previousPercent != null -> stringResource(R.string.map_agreement_change, values.previousPercent, percent)
        else -> stringResource(R.string.map_agreement_percent, percent)
    }
    Card(modifier.clickable { showMatrix = true }) {
        Column(Modifier.padding(start = 12.dp, end = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(headline, style = MaterialTheme.typography.labelLarge)
                TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "▲" else "▼") }
            }
            if (expanded) {
                listOf(
                    stringResource(R.string.map_agreement_labelled, hours(values.labelledHours)),
                    stringResource(R.string.map_agreement_unknown, hours(values.unknownHours)),
                    stringResource(R.string.map_agreement_counts, values.stops, values.moves),
                ).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
    if (showMatrix) {
        AlertDialog(
            onDismissRequest = { showMatrix = false },
            confirmButton = { TextButton(onClick = { showMatrix = false }) { Text(stringResource(R.string.selection_close)) } },
            title = { Text(stringResource(R.string.map_agreement_matrix_title)) },
            text = { ConfusionTable(values.result) },
        )
    }
}

/** Rows are what I labelled, columns what detection says, cells in minutes. */
@Composable
private fun ConfusionTable(result: AgreementResult) {
    Column(Modifier.horizontalScroll(rememberScrollState())) {
        Row {
            Cell(stringResource(R.string.map_agreement_matrix_corner), FIRST_WIDTH)
            Detected.entries.forEach { Cell(stringResource(it.title())) }
        }
        LabelClass.entries.forEach { labelClass ->
            Row {
                Cell(stringResource(ActivityClass.valueOf(labelClass.name).label()), FIRST_WIDTH)
                Detected.entries.forEach { Cell(minutes(result.millis(labelClass, it))) }
            }
        }
    }
}

@Composable
private fun Cell(text: String, width: androidx.compose.ui.unit.Dp = CELL_WIDTH) {
    Text(text, Modifier.width(width).padding(vertical = 4.dp), style = MaterialTheme.typography.bodySmall)
}

private fun Detected.title(): Int = when (this) {
    Detected.NOT_COVERED -> R.string.map_agreement_not_covered
    else -> ActivityClass.valueOf(name).label()
}

private fun hours(hours: Double) = formatNumber((hours * 10).roundToLong() / 10.0)

private fun minutes(millis: Long) = formatNumber((millis / 6_000.0).roundToLong() / 10.0)

private val FIRST_WIDTH = 80.dp
private val CELL_WIDTH = 64.dp
