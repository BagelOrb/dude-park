package com.bagelorb.dudepark.core.settings

import com.bagelorb.dudepark.core.testing.FakeSettingsDocuments
import com.bagelorb.dudepark.core.testing.FakeSettingsMirror
import com.bagelorb.dudepark.core.testing.InMemorySettingsStore
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** A settings file that can't be used: neither it nor the copy kept for the backup is destroyed while it may be good. */
@Category(TestKind.Logic::class)
class SettingsRecoveryTest {
    private val broken = """{"version":3,"values":{"tracking.fixIntervalSec"""
    private val good = """{"version":3,"values":{"tracking.fixIntervalSeconds":300}}"""
    private val copy = """{"version":3,"values":{"tracking.fixIntervalSeconds":120}}"""
    private val defaults = """{"version":3,"values":{}}"""
    private val changed = """{"version":3,"values":{"detection.maxGapMinutes":9}}"""
    private val store = InMemorySettingsStore(broken)
    private val mirror = FakeSettingsMirror()
    private val logged = mutableListOf<String>()

    /** A repository as the app start makes it: built, then the copy synced. */
    private fun start() = SettingsRepository(testSettingsSpec, store, FakeSettingsDocuments(), mirror) { logged += it }.also { it.syncMirror() }

    private fun interval(repository: SettingsRepository) = repository.settings.value[SettingKeys.LOC_INTERVAL_SECONDS]

    private fun change(repository: SettingsRepository) = repository.set("detection.maxGapMinutes", 9)

    private fun assertNothingWasTouched(text: String) {
        assertEquals(text, store.text)
        assertEquals(emptyList<String>(), store.aside)
        assertEquals(emptyList<String>(), mirror.written)
    }

    @Test
    fun theCopyReplacesAFileThatCannotBeParsed() {
        mirror.copy = copy

        assertEquals(120, interval(start()))

        assertEquals(copy, store.text)
        assertEquals(listOf(broken), store.aside)
        assertTrue(mirror.written.all { it == copy })
    }

    @Test
    fun withoutACopyTheDefaultsReplaceTheFileAndLaterStartsDoNotAskForIt() {
        assertEquals(60, interval(start()))
        start()

        assertEquals(defaults, store.text)
        assertEquals(listOf(broken), store.aside)
        assertEquals(1, mirror.reads)
    }

    @Test
    fun aCopyThatCannotBeParsedCountsAsNone() {
        mirror.copy = "also broken"

        start()

        assertEquals(defaults, store.text)
        assertEquals(defaults, mirror.written.last())
    }

    @Test
    fun whileTheCopyCannotBeReadNothingIsTouched() = runBlocking {
        mirror.unreadable = true

        val repository = start()
        repository.flushMirror()

        assertEquals(60, interval(repository))
        assertNothingWasTouched(broken)
        assertTrue(logged.any { "database is broken" in it })

        change(repository)

        assertEquals(changed, store.text)
        assertEquals(listOf(broken), store.aside)
        assertEquals(emptyList<String>(), mirror.written)
    }

    @Test
    fun aFileThatCannotBeReadOnceIsUsedAtTheNextStart() {
        store.text = good
        store.failingReads = 1

        assertEquals(60, interval(start()))
        assertNothingWasTouched(good)

        assertEquals(300, interval(start()))
        assertEquals(listOf(good), mirror.written)
    }

    @Test
    fun whileTheFileCannotBeReadTheCopyIsUsedWithoutWritingAnything() = runBlocking {
        store.text = good
        store.failingReads = 1
        mirror.copy = copy

        val repository = start()
        repository.flushMirror()

        assertEquals(120, interval(repository))
        assertNothingWasTouched(good)
    }

    @Test
    fun aChangeSetsAFileThatCouldNotBeReadAsideBeforeReplacingIt() {
        store.text = good
        store.failingReads = 1
        val repository = start()

        change(repository)
        repository.set("detection.maxGapMinutes", 8)

        assertEquals(listOf(good), store.aside)
        assertEquals(store.text, mirror.written.last())
    }

    @Test
    fun aFileThatCannotBeSetAsideIsNotReplaced() {
        store.text = good
        store.failingReads = 1
        store.isSetAsideFailing = true
        val repository = start()

        change(repository)

        assertEquals(9, repository.settings.value[SettingKeys.MAX_GAP_MINUTES])
        assertNothingWasTouched(good)
        assertTrue(logged.any { "Cannot set aside" in it })
    }

    @Test
    fun aStartThatFindsOnlyAFileSetAsideUsesTheCopy() {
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
        assertEquals(0, mirror.reads)
    }
}
