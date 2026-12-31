package com.bagelorb.dudepark.core.testing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.bagelorb.dudepark.core.ui.DudeParkTheme
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.UiTreeDumpOptions
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File

/** What [view] draws, as pixels; the test needs `@GraphicsMode(GraphicsMode.Mode.NATIVE)`. */
fun render(view: View): Bitmap {
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    view.draw(Canvas(bitmap))
    return bitmap
}

/** The folder that `scripts/ui-shots.py` collects screenshots in; null in a normal test run, which makes none. */
private val folder: File? = System.getenv("DUDEPARK_SHOTS")?.let(::File)

/** How `scripts/ui-shots.py` wants the screens to look: `light` (also in a normal test run), `dark` or `large` text. */
private val look: String? = System.getenv("DUDEPARK_SHOTS_LOOK")

private const val LARGE_TEXT = 2f

/** The app's theme in the look that is asked for. For a picture there is a background too, which a part of a screen lacks by itself. */
@Composable
fun TestTheme(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val fontScale = if (look == "large") LARGE_TEXT else density.fontScale
    CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
        DudeParkTheme(darkTheme = look == "dark") {
            if (folder == null) content() else Surface(color = MaterialTheme.colorScheme.background, content = content)
        }
    }
}

/**
 * Keeps what the screen shows now, when `scripts/ui-shots.py` runs the test: `name.png`, the same with numbered elements, and a
 * `name.uitree.json` that tells of each number what it says, does and where it is. A menu or dialog that is open is what gets the
 * picture, without the other two.
 */
@OptIn(ExperimentalRoborazziApi::class)
fun ComposeHost.shoot(name: String) {
    val folder = folder ?: return
    val top = windows().last()
    if (top != view) return shoot(name, render(top))
    render(view) // a sheet finds its place when it is drawn; the numbers have to be where the picture shows the elements
    idle()
    val options = RoborazziOptions(taskType = RoborazziTaskType.Record, uiTreeDumpOptions = UiTreeDumpOptions())
    view.captureRoboImage(File(folder, "$name.png"), options)
}

/** Keeps [image], a drawing that is no screen, in the same place. */
fun shoot(name: String, image: Bitmap) {
    val folder = folder ?: return
    File(folder, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
}
