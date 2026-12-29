package com.bagelorb.dudepark.core.environment

/** What differs from device to device and install to install, as far as the About overview and the battery use show it. */
interface DeviceEnvironment {
    val deviceModel: String
    val androidRelease: String
    val apiLevel: Int

    /** Version of the MapLibre library the app was built with. */
    val maplibreVersion: String

    /** Host the map tiles are loaded from. */
    val tilesHost: String

    /** Version name of Google Play services, or null if it can't be read (not installed, or not visible to the app). */
    fun playServicesVersion(): String?

    /** Whether Google Play services is installed and usable. */
    fun playServicesAvailable(): Boolean

    /** Size of the database file in bytes, or null if there is none. */
    fun databaseSizeBytes(): Long?

    /** What this phone's battery holds when full, about, or null if the phone doesn't tell. */
    fun batteryCapacityMah(): Int?
}
