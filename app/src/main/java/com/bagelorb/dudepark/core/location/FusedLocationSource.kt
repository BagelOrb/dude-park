package com.bagelorb.dudepark.core.location

import android.annotation.SuppressLint
import android.content.Context
import android.os.Looper
import com.bagelorb.dudepark.core.model.Loc
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * The app's [LocationSource]: continuous [locs] from Google Play Services' fused provider;
 * the one-shot GPS check is answered by [gps].
 */
class FusedLocationSource(
    context: Context,
    private val gps: GpsLocationSource = GpsLocationSource(context),
) : LocationSource {
    private val client = LocationServices.getFusedLocationProviderClient(context.applicationContext)

    override suspend fun lastKnownLoc(): Loc? = gps.lastKnownLoc()

    override suspend fun currentLoc(): LocResult = gps.currentLoc()

    // The caller must hold fine location; a SecurityException (also on revocation) fails the flow.
    @SuppressLint("MissingPermission")
    override fun locs(intervalMillis: Long, onCancelled: suspend (List<Loc>) -> Unit): Flow<Loc> = callbackFlow {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMillis)
            .setMinUpdateIntervalMillis(intervalMillis)
            .build()
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.locations.forEach { trySend(it.toLoc()) }
            }
        }
        // The request is asynchronous: without Play Services, or when it is refused, only this task fails.
        client.requestLocationUpdates(request, callback, Looper.getMainLooper())
            .addOnFailureListener { close(it) }
        awaitClose { client.removeLocationUpdates(callback) }
    }
}
