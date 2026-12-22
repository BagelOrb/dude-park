package com.bagelorb.dudepark.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.bagelorb.dudepark.core.activity.activityEstimateOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Receives Activity Recognition results (see `GoogleActivityUpdates`) and stores each as an activity estimate.
 * Never rename or move it: Play services holds `PendingIntent`s naming this class, also across app updates.
 */
class ActivityEstimateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val estimate = activityEstimateOf(intent) ?: return
        val repository = (context.applicationContext as DudeParkApplication).container.activityEstimateRepository
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                repository.save(estimate)
            } catch (e: Exception) {
                Log.e(TAG, "Could not store the activity estimate", e)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "ActivityReceiver"
    }
}
