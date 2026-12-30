package com.bagelorb.dudepark.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.bagelorb.dudepark.core.activity.activityEstimateOf
import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.model.ActivityEstimate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Receives Activity Recognition results (see `GoogleActivityUpdates`) and stores each as an activity estimate.
 * One that comes in while nothing is recorded is dropped, and ends the updates.
 * Never rename or move it: Play services holds `PendingIntent`s naming this class, also across app updates.
 */
class ActivityEstimateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val estimate = activityEstimateOf(intent) ?: return
        val container = (context.applicationContext as DudeParkApplication).container
        if (container.locationRecorder.endUpdatesUnlessRecording()) return
        val repository = container.activityEstimateRepository
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                saveEstimate(repository, estimate) { Log.e(TAG, "Could not store the activity estimate", it) }
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "ActivityReceiver"
    }
}

/** Stores [estimate]. A failure goes to [onFailure]: losing one estimate must not end the process (and the recording with it). */
@Suppress("TooGenericExceptionCaught") // whatever the database throws; logged by the caller
internal suspend fun saveEstimate(repository: ActivityEstimateRepository, estimate: ActivityEstimate, onFailure: (Exception) -> Unit) {
    try {
        repository.save(estimate)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        onFailure(e)
    }
}
