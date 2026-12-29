package com.bagelorb.dudepark.core.pictures

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import com.bagelorb.dudepark.core.model.Picture
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Of the provider that hands this app's own files to other apps, as in the manifest. */
fun fileAuthorityOf(context: Context): String = "${context.packageName}.fileprovider"

/**
 * How a picture is stored: its longest side is at most [maxPixels], [quality] (1–100) is that of the JPEG file, or lower where that would
 * be too large to store.
 */
data class PictureFormat(val maxPixels: Int, val quality: Int, val isSquare: Boolean = false)

/** Reads a picture the user chose or took. */
fun interface PictureReader {
    /** The picture behind [uri], upright and in [format]; null when it can't be read. */
    suspend fun read(uri: String, format: PictureFormat): Picture?
}

/**
 * Reads through [resolver] and keeps none of the file's other data, such as where the picture was taken. What was taken for this app
 * itself, which [ownAuthority] hands out, is deleted once it is read.
 */
class ContentPictureReader(
    private val resolver: ContentResolver,
    private val ownAuthority: String,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val log: (message: String, error: Throwable) -> Unit,
) : PictureReader {
    override suspend fun read(uri: String, format: PictureFormat): Picture? = withContext(dispatcher) {
        try {
            decode(uri, format)?.let { encode(it, format) }
        } catch (e: IOException) {
            log("Reading a picture failed", e)
            null
        } catch (e: SecurityException) {
            log("A picture may not be read", e)
            null
        } finally {
            if (uri.toUri().authority == ownAuthority) resolver.delete(uri.toUri(), null, null)
        }
    }

    private fun decode(uri: String, format: PictureFormat): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open(uri).use { BitmapFactory.decodeStream(it, null, size) }
        val shortest = minOf(size.outWidth, size.outHeight)
        if (shortest <= 0) return null
        val longest = maxOf(size.outWidth, size.outHeight)
        val options = BitmapFactory.Options()
        // Half the size as long as that is still enough: a photo at its full size may not fit in memory.
        while ((if (format.isSquare) shortest else longest) / (options.inSampleSize.coerceAtLeast(1) * 2) >= format.maxPixels) {
            options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
        }
        val bitmap = open(uri).use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        return fit(bitmap, open(uri).use { ExifInterface(it).uprightMatrix() }, format)
    }

    private fun open(uri: String) = resolver.openInputStream(uri.toUri()) ?: throw IOException("Nothing to read")

    private fun ExifInterface.uprightMatrix() = Matrix().apply {
        if (isFlipped) postScale(-1f, 1f)
        postRotate(rotationDegrees.toFloat())
    }

    /** Cut if it has to be square, turned [upright] and made no larger than asked. */
    private fun fit(bitmap: Bitmap, upright: Matrix, format: PictureFormat): Bitmap {
        val shortest = minOf(bitmap.width, bitmap.height)
        val width = if (format.isSquare) shortest else bitmap.width
        val height = if (format.isSquare) shortest else bitmap.height
        val scale = (format.maxPixels.toFloat() / maxOf(width, height)).coerceAtMost(1f)
        upright.postScale(scale, scale)
        return Bitmap.createBitmap(bitmap, (bitmap.width - width) / 2, (bitmap.height - height) / 2, width, height, upright, true)
    }

    private fun encode(bitmap: Bitmap, format: PictureFormat): Picture {
        var quality = format.quality
        val bytes = ByteArrayOutputStream()
        do {
            bytes.reset()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, bytes)
            quality -= QUALITY_STEP
        } while (bytes.size() > MAX_BYTES && quality > 0)
        return Picture(bytes.toByteArray())
    }

    private companion object {
        /** Android can't read a database row of more than 2 MB back; a little is left for what else is in it. */
        const val MAX_BYTES = 1_900_000

        const val QUALITY_STEP = 10
    }
}
