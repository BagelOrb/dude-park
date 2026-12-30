package com.bagelorb.dudepark.core.exits

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** [ExitHistory] from the [crashes] and Android's own list of this app's last exits. */
class AndroidExitHistory(private val context: Context, private val crashes: CrashLog) : ExitHistory {
    override suspend fun read() = withContext(Dispatchers.IO) {
        PastExits(crashes.read(), if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) exits() else null)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun exits(): List<AppExit> = context.getSystemService(ActivityManager::class.java)
        .getHistoricalProcessExitReasons(null, 0, 0) // of this app, of any process, all that are kept
        .map { info ->
            val reason = REASONS[info.reason] ?: ExitReason.UNKNOWN
            val hasStatus = reason == ExitReason.SIGNAL || reason == ExitReason.SELF
            val code = if (hasStatus) info.status else info.reason
            AppExit(Instant.ofEpochMilli(info.timestamp), reason, code, info.description?.ifBlank { null })
        }
        .sortedByDescending { it.time }

    private companion object {
        @SuppressLint("InlinedApi") // only compared with what Android gives; an older one never gives the later reasons
        val REASONS = mapOf(
            ApplicationExitInfo.REASON_CRASH to ExitReason.ERROR,
            ApplicationExitInfo.REASON_CRASH_NATIVE to ExitReason.NATIVE_ERROR,
            ApplicationExitInfo.REASON_ANR to ExitReason.NOT_RESPONDING,
            ApplicationExitInfo.REASON_LOW_MEMORY to ExitReason.LOW_MEMORY,
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE to ExitReason.TOO_MANY_RESOURCES,
            ApplicationExitInfo.REASON_USER_REQUESTED to ExitReason.BY_USER,
            ApplicationExitInfo.REASON_USER_STOPPED to ExitReason.BY_USER,
            ApplicationExitInfo.REASON_PERMISSION_CHANGE to ExitReason.PERMISSION_CHANGE,
            ApplicationExitInfo.REASON_PACKAGE_UPDATED to ExitReason.UPDATED,
            ApplicationExitInfo.REASON_SIGNALED to ExitReason.SIGNAL,
            ApplicationExitInfo.REASON_EXIT_SELF to ExitReason.SELF,
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE to ExitReason.SYSTEM,
            ApplicationExitInfo.REASON_DEPENDENCY_DIED to ExitReason.SYSTEM,
            ApplicationExitInfo.REASON_OTHER to ExitReason.SYSTEM,
            ApplicationExitInfo.REASON_FREEZER to ExitReason.SYSTEM,
            ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE to ExitReason.SYSTEM,
        )
    }
}
