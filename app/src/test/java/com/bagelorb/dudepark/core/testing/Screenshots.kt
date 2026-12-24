package com.bagelorb.dudepark.core.testing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View

/** What [view] draws, as pixels; the test needs `@GraphicsMode(GraphicsMode.Mode.NATIVE)`. */
fun render(view: View): Bitmap {
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    view.draw(Canvas(bitmap))
    return bitmap
}
