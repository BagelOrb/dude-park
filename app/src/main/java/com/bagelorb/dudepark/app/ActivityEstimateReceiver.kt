package com.bagelorb.dudepark.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.bagelorb.dudepark.core.activity.toActivityEstimate
import com.google.android.gms.location.ActivityRecognitionResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Receives Activity Recognition results (see `GoogleActivityUpdates`) and stores each as an activity estimate. */
class ActivityEstimateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = ActivityRecognitionResult.extractResult(intent) ?: return
        val estimate = toActivityEstimate(result.time, result.probableActivities)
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
