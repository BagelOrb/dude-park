package com.bagelorb.dudepark.core.export

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.testing.RefusingProvider
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class DocumentNameTest {
    private val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
    private val logged = mutableListOf<String>()

    @Before
    fun setUp() = RefusingProvider.register()

    @Test
    fun aProviderThatRefusesTheQueryGivesNoNameAndIsLogged() {
        assertNull(resolver.displayNameOf("content://${RefusingProvider.AUTHORITY}/1") { logged += it })

        assertTrue(logged.single().contains("SecurityException"))
        assertFalse(logged.single().contains("content:"))
    }
}
