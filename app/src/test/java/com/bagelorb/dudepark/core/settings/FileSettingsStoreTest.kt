package com.bagelorb.dudepark.core.settings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileSettingsStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun store() = FileSettingsStore(File(folder.root, "settings.json")) { }

    @Test
    fun aMissingFileReadsAsNull() {
        assertNull(store().read())
    }

    @Test
    fun whatIsWrittenIsReadBackByANewStore() {
        store().write("""{"version":1,"values":{}}""")

        assertEquals("""{"version":1,"values":{}}""", store().read())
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
        File(folder.root, "settings.json.tmp").writeText("""{"version":1,"val""")

        assertNull(store().read())
    }

    @Test
    fun aFileThatCannotBeReadReadsAsNullAndIsLogged() {
        val logged = mutableListOf<String>()
        // A directory that claims to be a file: reading it fails with an IOException.
        val unreadable = object : File(folder.newFolder().path) {
            override fun isFile() = true
        }

        assertNull(FileSettingsStore(unreadable) { logged += it }.read())
        assertTrue(logged.single().startsWith("Reading the settings file failed"))
    }

    private fun file(name: String) = File(folder.root, name)

    @Test
    fun settingAsideKeepsTheBytesUnderAnotherName() {
        file("settings.json").writeText("broken")

        assertTrue(store().setAside())

        assertNull(store().read())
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
    fun withoutAFileThereIsNothingSetAsideUntilOneWas() {
        assertFalse(store().setAside())
        file("settings.json.unreadable").writeText("earlier")

        assertTrue(store().setAside())
        assertEquals(listOf("settings.json.unreadable"), folder.root.list()!!.toList())
    }
}
