package com.bagelorb.dudepark.feature.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.ui.ActivityColors
import com.bagelorb.dudepark.core.ui.ActivitySwatch
import com.bagelorb.dudepark.core.ui.LEGEND_LINE_CLASS
import com.bagelorb.dudepark.core.ui.label
import com.bagelorb.dudepark.core.ui.legendClasses

/**
 * The legend as a card over the map: a "Legend" chip when collapsed; when [expanded], the four class swatches and a sample of the
 * track line. Tapping it calls [onToggle]. Always the light palette, like the map (the basemap is light in both app themes).
 */
@Composable
fun MapLegend(expanded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val description = stringResource(if (expanded) R.string.map_legend_hide_description else R.string.map_legend_chip_description)
    Surface(
        modifier = modifier.clickable(onClickLabel = description, role = Role.Button, onClick = onToggle),
        shape = MaterialTheme.shapes.medium,
        color = Color(0xEBFFFFFF),
        contentColor = Color(0xFF1F1F1F),
        shadowElevation = 2.dp,
    ) {
        if (!expanded) {
            Text(
                stringResource(R.string.map_legend_chip),
                Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelLarge,
            )
        } else {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp)) {
                legendClasses().forEach { activityClass ->
                    LegendRow(stringResource(activityClass.label())) { ActivitySwatch(activityClass, dark = false) }
                }
                LegendRow(stringResource(R.string.map_legend_line_solid)) { LineSample() }
            }
        }
    }
}

@Composable
private fun LegendRow(text: String, sample: @Composable () -> Unit) {
    Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.width(28.dp)) { sample() }
        Text(text, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall)
    }
}

/** A short sample of the track line: a class colour on its dark casing, like on the map. */
@Composable
private fun LineSample() {
    val color = Color(ActivityColors.lineColor(LEGEND_LINE_CLASS, dark = false).toColorInt())
    val casing = Color(ActivityColors.outline(dark = false))
    Canvas(Modifier.size(width = 28.dp, height = 16.dp)) {
        val y = size.height / 2
        drawLine(casing, Offset(2.dp.toPx(), y), Offset(size.width - 2.dp.toPx(), y), 5.dp.toPx(), StrokeCap.Round)
        drawLine(color, Offset(2.dp.toPx(), y), Offset(size.width - 2.dp.toPx(), y), 3.dp.toPx(), StrokeCap.Round)
    }
}
