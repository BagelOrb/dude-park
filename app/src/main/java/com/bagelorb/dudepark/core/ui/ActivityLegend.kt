package com.bagelorb.dudepark.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.core.model.ActivityClass

/**
 * One row of the five activity classes, each a swatch drawn like its map dot plus its name: colour is never the only cue.
 * [dark] picks the palette: the map is always light, so its legend overlay keeps the default; the Timeline follows the app theme.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActivityLegend(modifier: Modifier = Modifier, dark: Boolean = false) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ActivityClass.entries.forEach { activityClass ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ActivitySwatch(activityClass, dark)
                Text(stringResource(activityClass.label()), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** A 16 dp swatch drawn like the map dot of [activityClass]: fill, relief outline (grey ring for Unknown) and surface ring. */
@Composable
fun ActivitySwatch(activityClass: ActivityClass, dark: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier.size(16.dp)) {
        val unknown = activityClass == ActivityClass.UNKNOWN
        val ring = (if (unknown) 1.5.dp else 1.dp).toPx()
        val radius = size.minDimension / 2 - 2.dp.toPx() - ring
        drawCircle(Color(ActivityColors.surface(dark)), size.minDimension / 2)
        drawCircle(Color(ActivityColors.fill(activityClass, dark)), radius)
        drawCircle(
            Color(if (unknown) ActivityColors.unknownRing() else ActivityColors.outline(dark)),
            radius + ring / 2,
            style = Stroke(ring),
        )
    }
}
