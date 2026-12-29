package com.bagelorb.dudepark.core.settings

import com.bagelorb.dudepark.core.testing.TestKind
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.rules.TemporaryFolder

@Category(TestKind.Logic::class)
class FileSettingsStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun store() = FileSettingsStore(File(folder.root, "settings.json"))

    @Test
    fun aMissingFileReadsAsNull() {
        assertNull(store().read())
    }

    @Test
    fun whatIsWrittenIsReadBackByANewStore() {
        store().write("""{"version":2,"values":{}}""")

        assertEquals("""{"version":2,"values":{}}""", store().read())
    }

    @Test
    fun aSecondWriteReplacesTheFirstAndLeavesNoTemporaryFile() {
        store().write("first")
        store().write("second")

        assertEquals("second", store().read())
        assertEquals(listOf("settings.json"), folder.root.list()!!.toList())
    }

    @Test
    fun aHalfWrittenTemporaryFileFromACrashIsNotRead() {
        File(folder.root, "settings.json.tmp").writeText("""{"version":2,"val""")

        assertNull(store().read())
    }

    @Test
    fun aFileThatCannotBeReadIsNotTakenForAMissingOne() {
        // A directory that claims to be a file: reading it fails with an IOException.
        val unreadable = object : File(folder.newFolder().path) {
            override fun isFile() = true
        }

        assertThrows(IOException::class.java) { FileSettingsStore(unreadable).read() }
    }

    private fun file(name: String) = File(folder.root, name)

    @Test
    fun settingAsideKeepsTheBytesUnderAnotherName() {
        file("settings.json").writeText("broken")

        store().setAside()

        assertNull(store().read())
        assertTrue(store().hasSetAside())
        assertEquals("broken", file("settings.json.unreadable").readText())
    }

    @Test
    fun aSecondFileSetAsideDoesNotReplaceTheFirst() {
        file("settings.json").writeText("first")
        store().setAside()
        file("settings.json").writeText("second")

        store().setAside()

        assertEquals("first", file("settings.json.unreadable").readText())
        assertEquals("second", file("settings.json.unreadable2").readText())
    }

    @Test
    fun withoutAFileNothingIsSetAside() {
        store().setAside()

        assertFalse(store().hasSetAside())
    }

    @Test
    fun aFileThatCannotBeMovedStaysAndThatIsReported() {
        file("settings.json").writeText("broken")
        val stuck = object : File(folder.root, "settings.json") {
            override fun renameTo(dest: File) = false
        }

        assertThrows(IOException::class.java) { FileSettingsStore(stuck).setAside() }
        assertEquals("broken", file("settings.json").readText())
    }
}
