package com.bagelorb.dudepark.core.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.core.model.Picture

/** The head of a pin with this [look], for beside its name. */
@Composable
fun PinBadge(look: PinLook, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    Box(modifier.size(size).background(Color(look.color.argb), CircleShape), contentAlignment = Alignment.Center) {
        val picture = look.picture?.let { rememberBitmap(it) }
        if (picture != null) {
            val shape = Modifier.fillMaxSize().padding(2.dp).clip(CircleShape)
            Image(picture, contentDescription = null, shape, contentScale = ContentScale.Crop)
        } else {
            Icon(painterResource(look.icon.drawable), contentDescription = null, Modifier.size(size * LOGO_SHARE), tint = Color.White)
        }
    }
}

private const val LOGO_SHARE = 0.6f

/** The pixels of [picture]; null when they can't be read. */
@Composable
fun rememberBitmap(picture: Picture): ImageBitmap? =
    remember(picture) { BitmapFactory.decodeByteArray(picture.jpeg, 0, picture.jpeg.size)?.asImageBitmap() }
