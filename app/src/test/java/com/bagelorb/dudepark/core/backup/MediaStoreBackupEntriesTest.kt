package com.bagelorb.dudepark.core.backup

import android.content.Context
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.testing.FakeMediaProvider
import com.bagelorb.dudepark.core.testing.RefusingProvider
import com.bagelorb.dudepark.core.testing.TestKind
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Category(TestKind.Android::class)
class MediaStoreBackupEntriesTest {
    private val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver

    @Test
    fun anEntryIsPendingUntilItIsCompleted() {
        val media = FakeMediaProvider.register()
        val entries = MediaStoreBackupEntries(resolver) { _, error -> throw error }
        fun isPending() = media.entries.getValue(1).getAsInteger(MediaStore.MediaColumns.IS_PENDING)

        val entry = entries.create("one.db")
        entry.stream.use { it.write("0123".toByteArray()) }
        assertEquals(1, isPending())

        entries.complete(entry.uri)
        assertEquals(0, isPending())
        assertEquals("one.db", media.entries.getValue(1).getAsString(MediaStore.MediaColumns.DISPLAY_NAME))
        assertEquals("0123", media.fileOf(1).readText())
        assertEquals(4L, entries.sizeOf(entry.uri))
    }

    @Test
    fun anEntryThatStaysPendingIsAnError() {
        val media = FakeMediaProvider.register()
        val entries = MediaStoreBackupEntries(resolver) { _, error -> throw error }
        val entry = entries.create("one.db").also { it.stream.close() }
        media.refusesUpdates = true

        assertThrows(IOException::class.java) { entries.complete(entry.uri) }
    }

    @Test
    fun theSizeOfAnEntryThatCannotBeReadIsUnknown() {
        FakeMediaProvider.register()
        val logged = mutableListOf<String>()

        assertNull(MediaStoreBackupEntries(resolver) { message, _ -> logged += message }.sizeOf("content://media/external/file/42"))
        assertEquals(1, logged.size)
    }

    @Test
    fun aDeleteThatIsRefusedIsLoggedNotThrown() {
        RefusingProvider.register()
        val logged = mutableListOf<String>()

        MediaStoreBackupEntries(resolver) { _, error -> logged += error.javaClass.simpleName }.delete("content://${RefusingProvider.AUTHORITY}/1")

        assertEquals(listOf("SecurityException"), logged)
    }
}
