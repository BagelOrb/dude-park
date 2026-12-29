package com.bagelorb.dudepark.core.pictures

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.testing.TestKind
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Real image files, read and scaled for real. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Category(TestKind.Android::class)
class ContentPictureReaderTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val reader = ContentPictureReader(context.contentResolver, fileAuthorityOf(context), Dispatchers.Unconfined) { _, _ -> }

    /** A JPEG file with a red left half and a blue right half. */
    private fun photo(width: Int, height: Int, edit: (ExifInterface) -> Unit = {}): String {
        val file = File(context.cacheDir, "photo.jpg")
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        for (x in 0 until width) for (y in 0 until height) bitmap.setPixel(x, y, if (x < width / 2) Color.RED else Color.BLUE)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 100, it) }
        ExifInterface(file).apply(edit).saveAttributes()
        return "file://${file.path}"
    }

    private fun read(uri: String, format: PictureFormat): Bitmap? = runBlocking { reader.read(uri, format) }
        ?.let { BitmapFactory.decodeByteArray(it.jpeg, 0, it.jpeg.size) }

    private fun Bitmap.isRedAt(x: Int, y: Int) = Color.red(getPixel(x, y)) > 200 && Color.blue(getPixel(x, y)) < 60

    @Test
    fun aLargePhotoIsScaledToItsLongestSide() {
        val picture = checkNotNull(read(photo(900, 450), PictureFormat(100, 90)))

        assertEquals(100 to 50, picture.width to picture.height)
        assertTrue(picture.isRedAt(10, 25) && !picture.isRedAt(90, 25))
    }

    @Test
    fun aSquareIsTheMiddleAndASmallPhotoIsNotEnlarged() {
        val picture = checkNotNull(read(photo(90, 60), PictureFormat(100, 90, isSquare = true)))

        assertEquals(60 to 60, picture.width to picture.height)
        assertTrue(picture.isRedAt(5, 30) && !picture.isRedAt(55, 30))
    }

    @Test
    fun aPhotoTakenWithThePhoneOnItsSideIsTurnedUpright() {
        val uri = photo(90, 60) { it.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString()) }

        val picture = checkNotNull(read(uri, PictureFormat(90, 90)))

        assertEquals(60 to 90, picture.width to picture.height)
        assertTrue("what was left is on top", picture.isRedAt(30, 5) && !picture.isRedAt(30, 85))
    }

    @Test
    fun whereAPhotoWasTakenIsNotKept() {
        val uri = photo(90, 60) { it.setLatLong(52.0, 5.0) }

        val picture = checkNotNull(runBlocking { reader.read(uri, PictureFormat(90, 90)) })

        assertNull(ExifInterface(picture.jpeg.inputStream()).latLong)
    }

    @Test
    fun whatTheCameraTookForThisAppIsDeletedOnceRead() {
        val taken = File(context.cacheDir, "camera/picture.jpg").apply { parentFile?.mkdirs() }
        File(photo(90, 60).removePrefix("file://")).copyTo(taken, overwrite = true)

        val picture = read(FileProvider.getUriForFile(context, fileAuthorityOf(context), taken).toString(), PictureFormat(90, 90))

        assertEquals(90, picture?.width)
        assertFalse(taken.exists())
    }

    @Test
    fun whatIsNoPictureOrIsGoneGivesNothing() {
        val text = File(context.cacheDir, "text.jpg").apply { writeText("not a picture") }

        assertNull(read("file://${text.path}", PictureFormat(90, 90)))
        assertNull(read("file:///nowhere.jpg", PictureFormat(90, 90)))
    }

    @Test
    fun aPictureThatWouldBeTooLargeToStoreGetsALowerQuality() {
        val noise = Bitmap.createBitmap(2048, 1536, Bitmap.Config.ARGB_8888)
        val random = java.util.Random(1)
        noise.setPixels(IntArray(2048 * 1536) { random.nextInt() or (0xFF shl 24) }, 0, 2048, 0, 0, 2048, 1536)
        val file = File(context.cacheDir, "noise.png").apply { outputStream().use { noise.compress(Bitmap.CompressFormat.PNG, 100, it) } }

        val picture = checkNotNull(runBlocking { reader.read("file://${file.path}", PictureFormat(2048, 100)) })

        assertTrue("${picture.jpeg.size}", picture.jpeg.size <= 1_900_000)
    }
}
