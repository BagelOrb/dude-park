package com.bagelorb.dudepark.core.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.testing.RefusingProvider
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class MediaStoreBackupEntriesTest {
    @Test
    fun aDeleteThatIsRefusedIsLoggedNotThrown() {
        RefusingProvider.register()
        val logged = mutableListOf<String>()
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver

        MediaStoreBackupEntries(resolver) { _, error -> logged += error.javaClass.simpleName }.delete("content://${RefusingProvider.AUTHORITY}/1")

        assertEquals(listOf("SecurityException"), logged)
    }
}
