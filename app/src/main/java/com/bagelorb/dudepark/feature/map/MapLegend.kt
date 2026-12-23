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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.ui.ActivityColors
import com.bagelorb.dudepark.core.ui.ActivitySwatch
import com.bagelorb.dudepark.core.ui.LegendLine
import com.bagelorb.dudepark.core.ui.label
import com.bagelorb.dudepark.core.ui.legendClasses
import com.bagelorb.dudepark.core.ui.legendLines

/**
 * The legend as a card over the map: a "Legend" chip when collapsed; when [expanded], the five class swatches and the two line
 * styles. Tapping it calls [onToggle]. Always the light palette, like the map (the basemap is light in both app themes).
 */
@Composable
fun MapLegend(expanded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, layers: MapLayers = MapLayers()) {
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
                legendLines().forEach { line ->
                    LegendRow(stringResource(line.label())) { LineSample(line) }
                }
                if (MapLayer.LABELS in layers) LegendRow(stringResource(R.string.map_legend_labels)) { BandSample() }
                if (MapLayer.DISAGREEMENT in layers) LegendRow(stringResource(R.string.map_legend_disagreement)) { DisagreementSample() }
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

private fun LegendLine.label(): Int = when (this) {
    LegendLine.SOLID -> R.string.map_legend_line_solid
    LegendLine.DASHED -> R.string.map_legend_line_dashed
}

/** A short sample of the track line: solid in a class colour, or dashed grey, each on its dark casing like on the map. */
@Composable
private fun LineSample(line: LegendLine) {
    val color = ActivityColors.lineColor(line.sampleClass, dark = false).let { Color(android.graphics.Color.parseColor(it)) }
    val casing = Color(ActivityColors.outline(dark = false))
    val dashed = line == LegendLine.DASHED
    Canvas(Modifier.size(width = 28.dp, height = 16.dp)) {
        val y = size.height / 2
        val dash = if (dashed) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx() * 0.5f, 6.dp.toPx() * 0.5f)) else null
        val cap = if (dashed) StrokeCap.Butt else StrokeCap.Round
        drawLine(casing, Offset(2.dp.toPx(), y), Offset(size.width - 2.dp.toPx(), y), 5.dp.toPx(), cap, dash)
        drawLine(color, Offset(2.dp.toPx(), y), Offset(size.width - 2.dp.toPx(), y), 3.dp.toPx(), cap, dash)
    }
}

/** The translucent band of a label, in a class colour. */
@Composable
private fun BandSample() {
    val css = ActivityColors.lineColor(LegendLine.SOLID.sampleClass, dark = false)
    val color = Color(android.graphics.Color.parseColor(css)).copy(alpha = 0.35f)
    Canvas(Modifier.size(width = 28.dp, height = 16.dp)) {
        val end = Offset(size.width - 5.dp.toPx(), size.height / 2)
        drawLine(color, Offset(5.dp.toPx(), size.height / 2), end, 10.dp.toPx(), StrokeCap.Round)
    }
}

/** The dashed border of a disagreement: two dashed lines. */
@Composable
private fun DisagreementSample() {
    Canvas(Modifier.size(width = 28.dp, height = 16.dp)) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
        listOf(2.dp.toPx(), size.height - 2.dp.toPx()).forEach { y ->
            drawLine(Color(0xFF1F1F1F), Offset(2.dp.toPx(), y), Offset(size.width - 2.dp.toPx(), y), 2.dp.toPx(), pathEffect = dash)
        }
    }
}
