package com.bagelorb.dudepark.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Hears that the phone has started, or that this app was updated, and has tracking come back if it was on. Both are among the few
 * moments at which Android lets an app start a foreground service without being visible.
 */
class RestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        (context.applicationContext as DudeParkApplication).container.trackingResumer.onRestarted()
    }
}
