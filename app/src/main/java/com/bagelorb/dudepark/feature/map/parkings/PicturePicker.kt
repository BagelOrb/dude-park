package com.bagelorb.dudepark.feature.map.parkings

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.pictures.fileAuthorityOf
import java.io.File

/** The two ways to get a picture: from those on the phone, or with the camera app. Neither needs a permission. */
class PicturePicker(val choose: () -> Unit, val take: () -> Unit)

/** [onPicture] gets the URI of what was chosen or taken, also when the app was closed while the camera was open. */
@Composable
fun rememberPicturePicker(onPicture: (uri: String) -> Unit): PicturePicker {
    val context = LocalContext.current
    val chooser = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let { onPicture(it.toString()) } }
    val camera = rememberLauncherForActivityResult(TakePicture()) { isTaken -> if (isTaken) onPicture(cameraFile(context).toString()) }
    return PicturePicker(
        choose = { chooser.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
        take = {
            try {
                val uri = cameraFile(context)
                context.contentResolver.delete(uri, null, null) // or one that wasn't taken could show the one before
                camera.launch(uri)
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, R.string.vehicle_no_camera, Toast.LENGTH_LONG).show()
            }
        },
    )
}

/** The one file the camera app writes to, always the same, so it is still known after the app was closed; `file_paths.xml` allows it. */
private fun cameraFile(context: Context): Uri {
    val file = File(context.cacheDir, "camera/picture.jpg")
    file.parentFile?.mkdirs()
    return FileProvider.getUriForFile(context, fileAuthorityOf(context), file)
}
