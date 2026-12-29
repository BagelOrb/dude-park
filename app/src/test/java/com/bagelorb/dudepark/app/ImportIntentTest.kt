package com.bagelorb.dudepark.app

import android.content.Intent
import android.net.Uri
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class ImportIntentTest {
    private val file = Uri.parse("content://com.example.chat/files/failure.json")

    @Test
    fun aViewIntentCarriesTheFileInItsData() {
        assertEquals(file.toString(), importUriOf(Intent(Intent.ACTION_VIEW, file)))
    }

    @Test
    fun aSendIntentCarriesTheFileInExtraStreamNotInItsData() {
        val intent = Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, file)

        assertEquals(file.toString(), importUriOf(intent))
    }

    @Test
    fun aSendIntentWithOnlyTextIsNotAnImport() {
        assertNull(importUriOf(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "hello")))
    }

    @Test
    fun aViewIntentWithoutDataIsNotAnImport() {
        assertNull(importUriOf(Intent(Intent.ACTION_VIEW)))
    }

    @Test
    fun theLauncherIntentIsNotAnImport() {
        assertNull(importUriOf(Intent(Intent.ACTION_MAIN)))
    }

    @Test
    fun aSendIntentsDataIsIgnored() {
        assertNull(importUriOf(Intent(Intent.ACTION_SEND, file)))
    }

    @Test
    fun anIntentRestartedFromTheRecentsListIsNotImportedAgain() {
        val intent = Intent(Intent.ACTION_VIEW, file).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)

        assertNull(importUriOf(intent))
    }
}
