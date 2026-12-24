package com.bagelorb.dudepark.core.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.LocExtra
import java.time.Instant
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** One-shot GPS reads through the framework [LocationManager] GPS provider (the GPS check). */
class GpsLocationSource(private val context: Context) {

    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    suspend fun lastKnownLoc(): Loc? {
        if (!hasFine() || !gpsEnabled()) return null
        return try {
            locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.toLoc()
        } catch (_: SecurityException) {
            null
        }
    }

    suspend fun currentLoc(): LocResult {
        if (!hasFine()) return LocResult.PermissionMissing(approximateOnly = hasCoarse())
        if (!gpsEnabled()) return LocResult.GpsOff
        return try {
            val location = requestSingleLocation()
            if (location != null) LocResult.Received(location.toLoc()) else LocResult.NoLoc
        } catch (_: SecurityException) {
            LocResult.PermissionMissing(approximateOnly = hasCoarse())
        }
    }

    // Callers check hasFine() first and handle SecurityException if it's revoked meanwhile.
    @SuppressLint("MissingPermission")
    private suspend fun requestSingleLocation(): Location? = suspendCancellableCoroutine { continuation ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            locationManager.getCurrentLocation(
                LocationManager.GPS_PROVIDER,
                signal,
                ContextCompat.getMainExecutor(context),
            ) { location -> continuation.resume(location) }
        } else {
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) = continuation.resume(location)

                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

                override fun onProviderEnabled(provider: String) = Unit

                override fun onProviderDisabled(provider: String) = Unit
            }
            continuation.invokeOnCancellation { locationManager.removeUpdates(listener) }
            @Suppress("DEPRECATION")
            locationManager.requestSingleUpdate(LocationManager.GPS_PROVIDER, listener, Looper.getMainLooper())
        }
    }

    private fun gpsEnabled() = locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)

    private fun hasFine() = granted(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun hasCoarse() = granted(Manifest.permission.ACCESS_COARSE_LOCATION)

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}

internal fun Location.toLoc() = Loc(
    latitude = latitude,
    longitude = longitude,
    accuracyMeters = if (hasAccuracy()) accuracy else null,
    altitudeMeters = if (hasAltitude()) altitude else null,
    speedMetersPerSecond = if (hasSpeed()) speed else null,
    bearingDegrees = if (hasBearing()) bearing else null,
    time = Instant.ofEpochMilli(time),
    provider = provider ?: "unknown",
    extra = LocExtra.of(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hasSpeedAccuracy()) speedAccuracyMetersPerSecond else null),
)
