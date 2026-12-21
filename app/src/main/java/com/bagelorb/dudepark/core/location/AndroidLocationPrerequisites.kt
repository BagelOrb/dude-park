package com.bagelorb.dudepark.core.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat

class AndroidLocationPrerequisites(private val context: Context) : LocationPrerequisites {
    override fun locationAccess() = when {
        granted(Manifest.permission.ACCESS_FINE_LOCATION) -> LocationAccess.Precise
        granted(Manifest.permission.ACCESS_COARSE_LOCATION) -> LocationAccess.ApproximateOnly
        else -> LocationAccess.None
    }

    override fun notificationsGranted() =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || granted(Manifest.permission.POST_NOTIFICATIONS)

    override fun activityRecognitionGranted() =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || granted(Manifest.permission.ACTIVITY_RECOGNITION)

    override fun backgroundLocationGranted() =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    override fun isLocationEnabled(): Boolean {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
        return LocationManagerCompat.isLocationEnabled(manager)
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
