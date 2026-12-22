package com.bagelorb.dudepark.feature.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.ui.PinColor
import com.bagelorb.dudepark.core.ui.PinIcon

/** The logo or colour behind an [option] of the park pin settings; nothing for any other [key]. Its name is beside it. */
@Composable
internal fun PinOptionPreview(key: String, option: String, modifier: Modifier = Modifier) {
    when (key) {
        SettingKeys.PINS_VEHICLE_ICON.name, SettingKeys.PINS_BICYCLE_ICON.name ->
            Icon(painterResource(PinIcon.of(option).drawable), contentDescription = null, modifier.size(24.dp))
        SettingKeys.PINS_VEHICLE_COLOR.name, SettingKeys.PINS_BICYCLE_COLOR.name ->
            Box(modifier.size(24.dp).background(Color(PinColor.of(option).argb), CircleShape))
    }
}
