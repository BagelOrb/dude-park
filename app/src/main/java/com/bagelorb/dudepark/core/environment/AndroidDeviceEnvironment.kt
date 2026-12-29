package com.bagelorb.dudepark.core.environment

import android.content.Context
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability

/** [DeviceEnvironment] read from the system. */
class AndroidDeviceEnvironment(
    private val context: Context,
    private val databaseFileName: String,
    override val maplibreVersion: String,
    override val tilesHost: String,
) : DeviceEnvironment {
    override val deviceModel: String = Build.MODEL
    override val androidRelease: String = Build.VERSION.RELEASE
    override val apiLevel: Int = Build.VERSION.SDK_INT

    /** Needs the `<queries>` entry for the package in the manifest: on Android 11+ the lookup otherwise throws. */
    override fun playServicesVersion(): String? = try {
        context.packageManager.getPackageInfo(PLAY_SERVICES_PACKAGE, 0).versionName
    } catch (expected: PackageManager.NameNotFoundException) {
        null // not installed or not visible
    }

    override fun playServicesAvailable() =
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS

    override fun databaseSizeBytes(): Long? = context.getDatabasePath(databaseFileName).takeIf { it.exists() }?.length()

    override fun batteryCapacityMah(): Int? {
        val battery = context.getSystemService(BatteryManager::class.java) ?: return null
        val chargeMicroAmpHours = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        val percent = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (percent !in 1..100) return null
        // Some phones don't know the charge, or give it in another unit: then this is no size a phone battery has.
        return (chargeMicroAmpHours / 10L / percent).toInt().takeIf { it in PHONE_BATTERY_MAH }
    }

    private companion object {
        const val PLAY_SERVICES_PACKAGE = "com.google.android.gms"
        val PHONE_BATTERY_MAH = 500..30_000
    }
}
