package com.bagelorb.dudepark.feature.map

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.ui.ActivitySample
import com.bagelorb.dudepark.core.ui.SAMPLE_WIDTH
import com.bagelorb.dudepark.core.ui.label

/**
 * The legend as a card over the map: a "Legend" chip when collapsed; when [expanded], one row per activity class. Tapping it calls
 * [onToggle]. Always the light palette, like the map (the basemap is light in both app themes).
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
                ActivityClass.entries.forEach { activityClass ->
                    LegendRow(stringResource(activityClass.label())) { ActivitySample(activityClass, dark = false) }
                }
            }
        }
    }
}

@Composable
private fun LegendRow(text: String, sample: @Composable () -> Unit) {
    Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.width(SAMPLE_WIDTH)) { sample() }
        Text(text, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall)
    }
}
