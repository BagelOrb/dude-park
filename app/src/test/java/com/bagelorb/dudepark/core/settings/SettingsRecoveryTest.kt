package com.bagelorb.dudepark.core.settings

import com.bagelorb.dudepark.core.testing.FakeSettingsDocuments
import com.bagelorb.dudepark.core.testing.FakeSettingsMirror
import com.bagelorb.dudepark.core.testing.InMemorySettingsStore
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A settings file that can't be used: it is set aside, and the copy kept for the backup is not replaced by the defaults. */
class SettingsRecoveryTest {
    private val broken = """{"version":1,"values":{"tracking.fixIntervalSec"""
    private val copy = """{"version":1,"values":{"tracking.fixIntervalSeconds":120}}"""
    private val store = InMemorySettingsStore(broken)
    private val mirror = FakeSettingsMirror()
    private val logged = mutableListOf<String>()

    /** A repository as the app start makes it: built, then the copy synced. */
    private fun start() = SettingsRepository(testSettingsSpec, store, FakeSettingsDocuments(), mirror) { logged += it }.also { it.syncMirror() }

    private fun interval(repository: SettingsRepository) = repository.settings.value[SettingKeys.LOC_INTERVAL_SECONDS]

    /** A start, a backup and a change leave the copy as it was; the change is in the file. */
    private fun assertTheCopyIsLeftAlone() = runBlocking {
        val repository = start()
        assertEquals(60, interval(repository))

        repository.flushMirror()
        repository.set("detection.maxGapMinutes", 9)

        assertEquals(emptyList<String>(), mirror.written)
        assertEquals(listOf(broken), store.aside)
        assertEquals("""{"version":1,"values":{"detection.maxGapMinutes":9}}""", store.text)
    }

    @Test
    fun theCopyIsUsedWhenTheFileCannotBeParsed() {
        mirror.copy = copy

        val repository = start()

        assertEquals(120, interval(repository))
        assertEquals(copy, store.text)
        assertEquals(listOf(broken), store.aside)
        assertTrue(mirror.written.all { it == copy })
    }

    @Test
    fun withoutACopyTheDefaultsApplyAndNoneIsWritten() = assertTheCopyIsLeftAlone()

    @Test
    fun aCopyThatCannotBeParsedIsLeftAlone() {
        mirror.copy = "also broken"

        assertTheCopyIsLeftAlone()
    }

    @Test
    fun aCopyThatCannotBeReadIsLeftAloneAndLogged() {
        mirror.unreadable = true

        assertTheCopyIsLeftAlone()

        assertTrue(logged.any { "database is broken" in it })
    }

    @Test
    fun aStartThatDiedAfterSettingTheFileAsideStillUsesTheCopy() {
        store.setAside()
        mirror.copy = copy

        assertEquals(120, interval(start()))
        assertEquals(copy, store.text)
    }

    @Test
    fun aFileThatCanBeUsedIsNotSetAside() {
        store.text = copy

        start()

        assertEquals(emptyList<String>(), store.aside)
        assertEquals(listOf(copy), mirror.written)
    }
}
