package com.bagelorb.dudepark.app

import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Process

/**
 * Ends the app's process and lets it start again, for when it can't go on: at once, as after a crash, but without the message. Home opens
 * again if the app was in view. A recording is resumed by Android, which starts the sticky tracking service again.
 */
internal fun restartApp(context: Context) {
    val process = RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
    if (process.importance == RunningAppProcessInfo.IMPORTANCE_FOREGROUND) {
        context.startActivity(Intent.makeRestartActivityTask(ComponentName(context, MainActivity::class.java)))
    }
    Process.killProcess(Process.myPid())
}
