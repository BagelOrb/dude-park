package com.bagelorb.dudepark.feature.map

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R

/**
 * Tells that a map is without its streets, while [basemap] is the empty one. In the bottom right corner of the map it is just above the
 * my-location button. It is no button, so fingers go through it to the map.
 */
@Composable
internal fun NoStreetsIcon(basemap: Basemap.Shown?, modifier: Modifier = Modifier) {
    if (basemap != Basemap.Shown.EMPTY) return
    val colors = MaterialTheme.colorScheme
    Box(modifier.padding(end = 16.dp, bottom = 64.dp).size(32.dp).background(colors.surface, CircleShape), Alignment.Center) {
        val description = stringResource(R.string.map_no_streets)
        Icon(painterResource(R.drawable.ic_cloud_off), description, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
    }
}
