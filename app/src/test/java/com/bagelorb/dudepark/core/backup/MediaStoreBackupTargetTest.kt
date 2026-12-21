package com.bagelorb.dudepark.core.backup

import com.bagelorb.dudepark.core.testing.FakeBackupEntries
import com.bagelorb.dudepark.core.testing.FakeBackupState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MediaStoreBackupTargetTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val entries = FakeBackupEntries()
    private val state = FakeBackupState(installId = "abc")
    private val target = MediaStoreBackupTarget(entries, state)

    private fun snapshot(text: String): File = folder.newFile().apply { writeText(text) }

    private fun contentOf(uri: String) = entries.contents.getValue(uri).toString(Charsets.UTF_8)

    @Test
    fun theFirstBackupCreatesAFileNamedAfterTheInstallAndRemembersIt() {
        target.write(snapshot("one"))

        assertEquals(listOf("dudepark-backup-abc.db"), entries.createdNames)
        assertEquals("content://fake/1", state.fileUri)
        assertEquals("one", contentOf("content://fake/1"))
    }

    @Test
    fun theNextBackupOverwritesTheRememberedFileInsteadOfCreatingAnother() {
        target.write(snapshot("one"))
        target.write(snapshot("two"))

        assertEquals(1, entries.createdNames.size)
        assertEquals(1, entries.openedForOverwrite)
        assertEquals("two", contentOf("content://fake/1"))
    }

    @Test
    fun aRememberedFileThatIsGoneIsReplacedByANewEntry() {
        state.fileUri = "content://fake/old"
        target.write(snapshot("one"))

        assertEquals(1, entries.createdNames.size)
        assertEquals("content://fake/1", state.fileUri)
    }

    @Test
    fun aRememberedFileThatIsNoLongerWritableIsNeverTouchedAndANewEntryIsMade() {
        target.write(snapshot("one"))
        entries.gone += "content://fake/1"
        target.write(snapshot("two"))

        assertEquals("one", contentOf("content://fake/1"))
        assertEquals("two", contentOf("content://fake/2"))
        assertEquals("content://fake/2", state.fileUri)
    }

    @Test
    fun nothingIsRememberedUntilTheFirstWriteStarts() {
        assertNull(state.fileUri)
    }
}
