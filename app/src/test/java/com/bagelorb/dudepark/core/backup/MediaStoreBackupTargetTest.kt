package com.bagelorb.dudepark.core.backup

import com.bagelorb.dudepark.core.testing.FakeBackupEntries
import com.bagelorb.dudepark.core.testing.FakeBackupState
import com.bagelorb.dudepark.core.testing.TestKind
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.rules.TemporaryFolder

@Category(TestKind.Logic::class)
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
    fun theNextBackupIsWrittenToANewEntryAndThenTheOldOneIsDeleted() {
        target.write(snapshot("one"))
        target.write(snapshot("two"))

        assertEquals(setOf("content://fake/2"), entries.contents.keys)
        assertEquals("two", contentOf("content://fake/2"))
        assertEquals("content://fake/2", state.fileUri)
    }

    @Test
    fun aFailedWriteKeepsThePreviousBackupAndRemovesThePartialOne() {
        target.write(snapshot("one"))
        entries.failWrites = true

        assertThrows(IOException::class.java) { target.write(snapshot("two")) }

        assertEquals(setOf("content://fake/1"), entries.contents.keys)
        assertEquals("one", contentOf("content://fake/1"))
        assertEquals("content://fake/1", state.fileUri)
    }

    @Test
    fun aRememberedEntryThatIsAlreadyGoneIsNoProblem() {
        state.fileUri = "content://fake/old"
        target.write(snapshot("one"))

        assertEquals("content://fake/1", state.fileUri)
        assertEquals(setOf("content://fake/1"), entries.contents.keys)
    }

    @Test
    fun nothingIsRememberedBeforeTheFirstWrite() {
        assertFalse(state.fileUri != null)
        assertTrue(entries.contents.isEmpty())
    }
}
