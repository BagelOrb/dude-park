package com.bagelorb.dudepark.core.actions.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.ui.label
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import com.bagelorb.dudepark.domain.classification.PeriodEdits
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** A button for each of the [edits] of an activity period. They name the period, as a selection can be a longer or shorter time. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PeriodEditButtons(
    edits: PeriodEdits,
    onMerge: (ActivityPeriod, ActivityClass) -> Unit,
    onUndoMerges: (ActivityPeriod) -> Unit,
    modifier: Modifier = Modifier,
) {
    val period = edits.period
    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(ZoneId.systemDefault())
    val start = time.format(Instant.ofEpochMilli(period.startMillis))
    val end = time.format(Instant.ofEpochMilli(period.endMillis))
    val name = stringResource(R.string.period_name, stringResource(period.activityClass.label()), start, end)
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        edits.mergeInto.forEach { into ->
            TextButton(onClick = { onMerge(period, into) }) {
                Text(stringResource(R.string.period_merge, name, stringResource(into.label())))
            }
        }
        if (edits.isMerged) {
            TextButton(onClick = { onUndoMerges(period) }) { Text(stringResource(R.string.period_undo_merges, name)) }
        }
    }
}
