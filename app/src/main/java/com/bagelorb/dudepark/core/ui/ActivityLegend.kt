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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.core.model.ActivityClass

/**
 * One row of the four activity classes, each an [ActivitySample] plus its name: colour is never the only cue.
 * [dark] picks the palette: the map is always light, so its legend overlay keeps the default; the Timeline follows the app theme.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActivityLegend(modifier: Modifier = Modifier, dark: Boolean = false) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ActivityClass.entries.forEach { activityClass ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ActivitySample(activityClass, dark)
                Text(stringResource(activityClass.label()), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/**
 * The sample of [activityClass] in a legend: a dot on a piece of its line, drawn like both on the map. The line has its casing, the dot
 * its relief outline and surface ring; line and dot have the one colour of the class.
 */
@Composable
fun ActivitySample(activityClass: ActivityClass, dark: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier.size(width = SAMPLE_WIDTH, height = SAMPLE_HEIGHT)) {
        val color = Color(ActivityColors.fill(activityClass, dark))
        val casing = Color(ActivityColors.outline(dark))
        val casingWidth = 5.dp.toPx()
        val start = Offset(casingWidth / 2, center.y)
        val end = Offset(size.width - casingWidth / 2, center.y)
        drawLine(casing, start, end, casingWidth, StrokeCap.Round)
        drawLine(color, start, end, 3.dp.toPx(), StrokeCap.Round)
        val ring = 1.dp.toPx()
        val outer = size.height / 2
        val radius = outer - 2.dp.toPx() - ring
        drawCircle(Color(ActivityColors.surface(dark)), outer)
        drawCircle(color, radius)
        drawCircle(casing, radius + ring / 2, style = Stroke(ring))
    }
}

/** The room [ActivitySample] takes. */
val SAMPLE_WIDTH = 28.dp
private val SAMPLE_HEIGHT = 16.dp
