package com.bagelorb.dudepark.app

import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat

/**
 * The export file an [intent] asks the app to open, or null if it asks for something else. `ACTION_VIEW` carries the file in its
 * data, `ACTION_SEND` in `EXTRA_STREAM`. An intent the system replays when the app is reopened from the recents list is ignored,
 * so the same file isn't opened again.
 */
fun importUriOf(intent: Intent): String? {
    if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
    return when (intent.action) {
        Intent.ACTION_VIEW -> intent.data?.toString()
        Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.toString()
        else -> null
    }
}
