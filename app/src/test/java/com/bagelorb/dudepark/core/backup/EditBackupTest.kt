package com.bagelorb.dudepark.core.backup

import com.bagelorb.dudepark.core.testing.TestKind
import java.time.Duration
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.Logic::class)
class EditBackupTest {
    private var backups = 0
    private var tracking = false

    @Test
    fun severalEditsInARowGiveOneBackupAfterTheQuietTime() = runTest {
        val editBackup = EditBackup(backgroundScope, { Duration.ofSeconds(10) }, { tracking }) { backups++ }

        editBackup.onDataEdited()
        advanceTimeBy(9_000)
        editBackup.onDataEdited()
        advanceTimeBy(9_000)
        assertEquals(0, backups)
        advanceTimeBy(1_001)

        assertEquals(1, backups)
    }

    @Test
    fun anEditWhileABackupIsRunningLetsItFinishAndBacksUpAgain() = runTest {
        var started = 0
        val editBackup = EditBackup(backgroundScope, { Duration.ofSeconds(10) }, { tracking }) {
            started++
            delay(5_000)
            backups++
        }
        editBackup.onDataEdited()
        advanceTimeBy(11_000)
        assertEquals(1, started)

        editBackup.onDataEdited()
        advanceTimeBy(30_000)

        assertEquals(2, backups)
    }

    @Test
    fun whileTrackingTheRecorderBacksUpItself() = runTest {
        val editBackup = EditBackup(backgroundScope, { Duration.ofSeconds(10) }, { tracking }) { backups++ }
        tracking = true

        editBackup.onDataEdited()
        advanceTimeBy(20_000)
        runCurrent()

        assertEquals(0, backups)
    }
}
