package com.bagelorb.dudepark.feature.account

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.testing.TestKind
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class ExportShareTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    // FileProvider remembers the roots of its first use in a static map, but Robolectric gives every test its own cache folder.
    @Before
    fun forgetTheProvidersRoots() {
        val cache = FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }.get(null) as MutableMap<*, *>
        cache.clear()
    }

    private fun exportFile(): File = File(context.cacheDir, "exports/dudepark-export-2026-12-20_2026-12-21.json").also {
        it.parentFile?.mkdirs()
        it.writeText("{\"format\": \"dudepark-export\"}")
    }

    @Test
    fun theShareIntentSendsJsonThroughTheFileProviderWithAReadGrant() {
        val intent = exportShareIntent(context, exportFile())

        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("application/json", intent.type)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        assertEquals("content://${context.packageName}.fileprovider/exports/dudepark-export-2026-12-20_2026-12-21.json", uri.toString())
    }

    @Test
    fun theGrantAlsoCoversTheClipDataSoTheChooserPassesItOn() {
        val intent = exportShareIntent(context, exportFile())

        assertEquals(1, intent.clipData?.itemCount)
        assertEquals(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java), intent.clipData?.getItemAt(0)?.uri)
    }

    @Test
    fun theProviderServesTheFileThatWasWritten() {
        val intent = exportShareIntent(context, exportFile())
        val uri = checkNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))

        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }

        assertEquals("{\"format\": \"dudepark-export\"}", text)
    }
}
