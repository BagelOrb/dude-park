package com.bagelorb.dudepark.feature.tracking

import android.content.Intent

/** Has [this] intent for the app ask for the tracking screen, to be read by [asksForTracking]. */
internal fun Intent.askingForTracking(): Intent = putExtra(EXTRA_TRACKING, true)

/** Whether [intent] asks the app for the tracking screen. One that the system replays from the recents list is old, and doesn't. */
fun asksForTracking(intent: Intent): Boolean =
    intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0 && intent.getBooleanExtra(EXTRA_TRACKING, false)

private const val EXTRA_TRACKING = "com.bagelorb.dudepark.extra.TRACKING"
