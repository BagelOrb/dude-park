package com.bagelorb.dudepark.core.backup

import com.bagelorb.dudepark.core.testing.FakeBackupEntries
import com.bagelorb.dudepark.core.testing.FakeBackupState
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import java.io.IOException
import java.time.Duration
import java.time.ZoneOffset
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
    private val clock = TestClock()
    private var keeping = BackupKeeping(days = 3, muchLessPercent = 50)
    private val target = MediaStoreBackupTarget(entries, state, { ZoneOffset.UTC }) { keeping }

    /** A small one has its text as its content. */
    private fun snapshot(text: String, kind: BackupKind = BackupKind.FULL) =
        Snapshot(folder.newFile().apply { writeText(text) }, kind, clock.instant(), text.takeIf { kind == BackupKind.SMALL })

    /** What the copies that still exist hold, oldest first. */
    private fun texts() = entries.contents.values.map { it.toString(Charsets.UTF_8) }

    private fun writeAfter(wait: Duration, text: String, kind: BackupKind = BackupKind.FULL) {
        clock.advance(wait)
        target.write(snapshot(text, kind))
    }

    @Test
    fun aCopyIsNamedAfterItsTimeAndTheInstallAndRemembered() {
        target.write(snapshot("one"))

        assertEquals(listOf("dudepark-full-2026-01-01-1000-abc.db"), entries.createdNames)
        assertEquals(listOf(BackupCopy("content://fake/1", clock.instant(), 3, BackupKind.FULL)), state.copies)
        assertEquals(listOf("one"), texts())
    }

    @Test
    fun aLaterCopyOfTheSameDayReplacesTheEarlierOne() {
        target.write(snapshot("one"))
        writeAfter(Duration.ofMinutes(30), "two")

        assertEquals(listOf("two"), texts())
        assertEquals(listOf("content://fake/2"), state.copies.map { it.uri })
    }

    @Test
    fun theLastCopiesOfTheDaysBeforeAreKept() {
        listOf("1st, 22:00", "2nd, 10:00", "2nd, 22:00", "3rd, 10:00", "3rd, 22:00", "4th, 10:00").forEach { writeAfter(Duration.ofHours(12), it) }

        assertEquals(listOf("2nd, 22:00", "3rd, 22:00", "4th, 10:00"), texts())
    }

    @Test
    fun aCopyThatHoldsMuchMoreThanTheNewOneIsKeptUntilOneHoldsAsMuch() {
        target.write(snapshot("a full year of locs"))

        writeAfter(Duration.ofMinutes(30), "a day")
        writeAfter(Duration.ofDays(5), "2 days")
        assertEquals("backups go on meanwhile", listOf("a full year of locs", "a day", "2 days"), texts())

        writeAfter(Duration.ofMinutes(30), "a full year restored")
        assertEquals(listOf("a day", "a full year restored"), texts())
    }

    @Test
    fun aCopyThatHoldsALittleLessReplacesTheOther() {
        target.write(snapshot("0123456789"))
        writeAfter(Duration.ofMinutes(30), "01234")

        assertEquals(listOf("01234"), texts())
    }

    @Test
    fun aFailedWriteKeepsThePreviousBackupAndRemovesThePartialOne() {
        target.write(snapshot("one"))
        entries.failWrites = true

        assertThrows(IOException::class.java) { target.write(snapshot("two")) }

        assertEquals(listOf("one"), texts())
        assertEquals(listOf("content://fake/1"), state.copies.map { it.uri })
    }

    @Test
    fun aCopyIsPendingUntilItIsWrittenCompletely() {
        entries.failWrites = true
        entries.canDelete = false // as when the app is ended before it can clean up
        assertThrows(IOException::class.java) { target.write(snapshot("one")) }
        assertEquals(setOf("content://fake/1"), entries.pending)

        entries.failWrites = false
        target.write(snapshot("two"))
        assertEquals(setOf("content://fake/1"), entries.pending)
        assertEquals(listOf("content://fake/2"), state.copies.map { it.uri })
    }

    @Test
    fun aCopyThatCannotBeCompletedLeavesThePreviousOne() {
        target.write(snapshot("one"))
        entries.failCompleting = true

        assertThrows(IOException::class.java) { target.write(snapshot("two")) }

        assertEquals(listOf("one"), texts())
        assertEquals(listOf("content://fake/1"), state.copies.map { it.uri })
    }

    /** As after the update from a version that didn't remember the size. */
    private fun writeAndForgetTheSize(text: String) {
        target.write(snapshot(text))
        state.copies = state.copies.map { it.copy(bytes = null) }
    }

    @Test
    fun aCopyWhoseSizeWasNotRememberedStaysIfItHoldsMuchMore() {
        writeAndForgetTheSize("a full year of locs")

        writeAfter(Duration.ofMinutes(30), "a day")
        assertEquals(listOf("a full year of locs", "a day"), texts())
        assertEquals(listOf(5L, 19L), state.copies.map { it.bytes })

        writeAfter(Duration.ofMinutes(30), "a full year again")
        assertEquals(listOf("a full year again"), texts())
    }

    @Test
    fun aCopyWhoseSizeCannotBeFoundOutIsNeverDeleted() {
        writeAndForgetTheSize("one")
        entries.knowsSizes = false

        repeat(5) { writeAfter(Duration.ofDays(1), "after $it") }

        assertEquals(listOf("one", "after 2", "after 3", "after 4"), texts())
    }

    @Test
    fun aRememberedCopyThatIsAlreadyGoneIsNoProblem() {
        state.copies = listOf(BackupCopy("content://fake/old", clock.instant(), 3, BackupKind.FULL))
        target.write(snapshot("one"))

        assertEquals(listOf("content://fake/1"), state.copies.map { it.uri })
    }

    @Test
    fun copiesThatAreNotRememberedAreNeverDeleted() {
        target.write(snapshot("before"))
        state.copies = emptyList()

        repeat(5) { writeAfter(Duration.ofDays(1), "after $it") }

        assertEquals("before", texts().first())
    }

    @Test
    fun smallCopiesNeverPushOutAFullOneNorTheOtherWayAround() {
        val small = BackupKind.SMALL
        writeAfter(Duration.ZERO, "all of the 1st")
        writeAfter(Duration.ofHours(1), "s1", small)
        writeAfter(Duration.ofHours(1), "s2", small)
        writeAfter(Duration.ofDays(1), "all of the 2nd")
        writeAfter(Duration.ofHours(1), "s3", small)
        writeAfter(Duration.ofHours(1), "s4", small)
        repeat(5) { writeAfter(Duration.ofDays(1), "later $it", small) }

        assertEquals(listOf("all of the 1st", "all of the 2nd", "later 2", "later 3", "later 4"), texts())
        assertTrue(entries.createdNames[1].startsWith("dudepark-small-2026-01-01-1100-"))
    }

    @Test
    fun fullCopiesReplaceEachOtherAlsoWithSmallOnesBetween() {
        writeAfter(Duration.ZERO, "a full one")
        writeAfter(Duration.ofMinutes(1), "s", BackupKind.SMALL)
        writeAfter(Duration.ofMinutes(1), "a full one more")

        assertEquals(listOf("s", "a full one more"), texts())
    }

    @Test
    fun aSmallCopyOfWhatTheLastOneHoldsIsNotWritten() {
        assertTrue(target.write(snapshot("same", BackupKind.SMALL)))
        clock.advance(Duration.ofDays(1))

        assertFalse(target.write(snapshot("same", BackupKind.SMALL)))
        assertTrue(target.write(snapshot("other", BackupKind.SMALL)))
        assertTrue("back as it was before", target.write(snapshot("same", BackupKind.SMALL)))
    }

    @Test
    fun aSmallCopyThatTheUserDeletedIsWrittenAgain() {
        target.write(snapshot("same", BackupKind.SMALL))
        entries.contents.clear()

        assertTrue(target.write(snapshot("same", BackupKind.SMALL)))
    }

    @Test
    fun aSmallCopyThatFailedIsNotTakenForWritten() {
        entries.failWrites = true
        assertThrows(IOException::class.java) { target.write(snapshot("same", BackupKind.SMALL)) }
        entries.failWrites = false

        assertTrue(target.write(snapshot("same", BackupKind.SMALL)))
    }
}
