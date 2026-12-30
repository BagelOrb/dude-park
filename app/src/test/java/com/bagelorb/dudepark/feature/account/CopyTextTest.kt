package com.bagelorb.dudepark.feature.account

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
@Category(TestKind.Android::class)
class CopyTextTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun copied(): String {
        copyText(context, "About", "some text")
        return context.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
    }

    @Test
    @Config(sdk = [25])
    fun anOlderAndroidSaysThatItIsCopied() {
        assertEquals("some text", copied())
        assertEquals("Copied", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun aNewerAndroidShowsItItself() {
        assertEquals("some text", copied())
        assertNull(ShadowToast.getLatestToast())
    }
}
