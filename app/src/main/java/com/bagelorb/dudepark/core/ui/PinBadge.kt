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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.core.model.Picture

/** The head of a pin with this [look], for beside its name; [isFaded] when it has left. */
@Composable
fun PinBadge(look: PinLook, modifier: Modifier = Modifier, size: Dp = 40.dp, isFaded: Boolean = false) {
    val color = Color(look.color.argb)
    val veil = Color.White.copy(alpha = VEIL)
    val disc = Modifier.background(if (look.isGuess) veil else color, CircleShape)
    val head = if (look.isGuess) disc.dashedCircle(color) else disc
    Box(modifier.size(size).alpha(if (isFaded) SEEN_THROUGH else 1f).then(head), contentAlignment = Alignment.Center) {
        val picture = look.picture?.let { rememberBitmap(it) }
        if (picture != null) {
            val shape = Modifier.fillMaxSize().padding(2.dp).clip(CircleShape)
            val alpha = if (look.isGuess) SEEN_THROUGH else 1f
            Image(picture, contentDescription = null, shape, contentScale = ContentScale.Crop, alpha = alpha)
        } else {
            val tint = if (look.isGuess) color else Color.White
            Icon(painterResource(look.icon.drawable), contentDescription = null, Modifier.size(size * LOGO_SHARE), tint)
        }
    }
}

private const val LOGO_SHARE = 0.6f
private const val SEEN_THROUGH = 0.5f

/** Of the white behind a guess, so that it shows on any background. */
private const val VEIL = 0.7f

/** The outline of what is only a guess. */
fun Modifier.dashedCircle(color: Color): Modifier = drawBehind {
    val width = 1.5.dp.toPx()
    val dash = 3.dp.toPx()
    val stroke = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)))
    drawCircle(color, (size.minDimension - width) / 2, style = stroke)
}

/** The pixels of [picture]; null when they can't be read. */
@Composable
fun rememberBitmap(picture: Picture): ImageBitmap? =
    remember(picture) { BitmapFactory.decodeByteArray(picture.jpeg, 0, picture.jpeg.size)?.asImageBitmap() }
