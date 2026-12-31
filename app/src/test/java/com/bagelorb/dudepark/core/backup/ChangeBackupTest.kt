package com.bagelorb.dudepark.core.backup

import com.bagelorb.dudepark.core.testing.TestKind
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.Logic::class)
class ChangeBackupTest {
    private var backups = 0
    private var fails = false

    private fun changeBackup(scope: CoroutineScope, takes: Long = 0) =
        ChangeBackup(scope, { Duration.ofSeconds(10) }, { Duration.ofMinutes(30) }) {
            delay(takes)
            backups++
            !fails
        }

    @Test
    fun severalChangesInARowGiveOneCopyTenSecondsAfterTheFirst() = runTest {
        val changes = changeBackup(backgroundScope)

        repeat(9) {
            changes.onChanged()
            advanceTimeBy(1_000)
        }
        assertEquals(0, backups)
        advanceTimeBy(1_001)

        assertEquals(1, backups)
    }

    @Test
    fun changesThatNeverPauseAreCopiedAllTheSame() = runTest {
        val changes = changeBackup(backgroundScope)

        repeat(60) {
            changes.onChanged()
            advanceTimeBy(1_000)
        }

        assertEquals(true, backups >= 5)
    }

    @Test
    fun aChangeDuringACopyGivesAnother() = runTest {
        val changes = changeBackup(backgroundScope, takes = 5_000)
        changes.onChanged()
        advanceTimeBy(12_000)
        changes.onChanged()
        advanceTimeBy(60_000)

        assertEquals(2, backups)
    }

    @Test
    fun aCopyThatFailedIsTriedAgainWithoutAnotherChange() = runTest {
        fails = true
        changeBackup(backgroundScope).onChanged()
        advanceTimeBy(11_000)
        assertEquals(1, backups)

        fails = false
        advanceTimeBy(Duration.ofMinutes(31).toMillis())
        advanceTimeBy(Duration.ofHours(5).toMillis())

        assertEquals(2, backups)
    }

    @Test
    fun aChangeAfterAFailureDoesNotWaitForTheRetry() = runTest {
        fails = true
        val changes = changeBackup(backgroundScope)
        changes.onChanged()
        advanceTimeBy(60_000)
        assertEquals(1, backups)

        fails = false
        changes.onChanged()
        advanceTimeBy(10_001)

        assertEquals(2, backups)
    }
}
