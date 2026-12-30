package com.bagelorb.dudepark.core.exits

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.testing.TestKind
import java.io.File
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
@Category(TestKind.Android::class)
class AndroidExitHistoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val log = CrashLog(File(context.noBackupFilesDir, "crashes"))

    private fun ended(time: String, reason: Int, status: Int = 0, description: String? = null) {
        val exit = ApplicationExitInfoBuilder.newBuilder().setTimestamp(Instant.parse(time).toEpochMilli()).setReason(reason).setStatus(status)
            .setDescription(description).build()
        shadowOf(context.getSystemService(ActivityManager::class.java)).addApplicationExitInfo(exit)
    }

    private fun read() = runBlocking { AndroidExitHistory(context, log).read() }

    @Test
    fun theExitsAndroidKeepsAreReadNewestFirst() {
        ended("2026-03-05T10:00:00Z", ApplicationExitInfo.REASON_LOW_MEMORY)
        ended("2026-03-05T11:00:00Z", ApplicationExitInfo.REASON_ANR, description = "Input dispatching timed out")

        assertEquals(
            listOf(
                AppExit(Instant.parse("2026-03-05T11:00:00Z"), ExitReason.NOT_RESPONDING, 6, "Input dispatching timed out"),
                AppExit(Instant.parse("2026-03-05T10:00:00Z"), ExitReason.LOW_MEMORY, 3, null),
            ),
            read().exits,
        )
    }

    @Test
    fun aSignalComesWithItsNumber() {
        ended("2026-03-05T10:00:00Z", ApplicationExitInfo.REASON_SIGNALED, status = 9)

        assertEquals(ExitReason.SIGNAL to 9, read().exits!!.single().let { it.reason to it.code })
    }

    @Test
    fun aReasonOfALaterAndroidIsUnknownWithItsNumber() {
        ended("2026-03-05T10:00:00Z", 99)

        assertEquals(ExitReason.UNKNOWN to 99, read().exits!!.single().let { it.reason to it.code })
    }

    @Test
    fun theCrashesComeFromTheLog() {
        val crash = Crash(Instant.parse("2026-03-05T10:00:00Z"), "0.2", "main", "trace")
        log.save(crash)

        assertEquals(listOf(crash), read().crashes)
    }
}
