package com.bagelorb.dudepark.core.settings

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.testing.TestKind
import java.io.IOException
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** A provider of another app may refuse a picked or shared document with any exception: the callers handle [IOException]. */
@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class ContentResolverSettingsDocumentsTest {
    private val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
    private val documents = ContentResolverSettingsDocuments(resolver)
    private val uri = "content://com.example.files/1"

    @Test
    fun aDocumentIReadNoLongerMayIsAnIoFailure() {
        shadowOf(resolver).registerInputStreamSupplier(Uri.parse(uri)) { throw SecurityException("no grant") }

        assertThrows(IOException::class.java) { documents.read(uri) }
    }

    @Test
    fun aDocumentIMayNotWriteIsAnIoFailure() {
        shadowOf(resolver).registerOutputStreamSupplier(Uri.parse(uri)) { throw SecurityException("no grant") }

        assertThrows(IOException::class.java) { documents.write(uri, "{}") }
    }
}
