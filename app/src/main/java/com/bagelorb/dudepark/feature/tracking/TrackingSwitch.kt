package com.bagelorb.dudepark.feature.tracking

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * Whether the user wants tracking, as last said with *Start* or *Stop*, kept so that it outlives a reboot and an update of the app. Unlike
 * [TrackingState] it says nothing about whether it works: no failure, crash or damage to the database turns it off. It isn't in the
 * database, as restoring a backup would bring back what was wanted then.
 */
class TrackingSwitch(private val prefs: SharedPreferences) {
    /** A change is on disk soon after, and in any case before Android regards the service call or broadcast that made it as done. */
    var isOn: Boolean
        get() = prefs.getBoolean(KEY_IS_ON, false)
        set(value) {
            isSaidNow = true
            prefs.edit { putBoolean(KEY_IS_ON, value) }
        }

    /** Whether it was said in this process, and so after any restart of the phone or update of the app. */
    var isSaidNow = false
        private set

    companion object {
        private const val FILE_NAME = "tracking"
        private const val KEY_IS_ON = "is_on"

        fun of(context: Context) = TrackingSwitch(context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE))
    }
}
