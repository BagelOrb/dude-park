package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.environment.DeviceEnvironment

/** A device as the test wants it; change the vars between steps. */
class FakeDeviceEnvironment(
    override val deviceModel: String = "Pixel 9",
    override val androidRelease: String = "15",
    override val apiLevel: Int = 35,
    override val maplibreVersion: String = "13.8.0",
    override val tilesHost: String = "tiles.example.org",
    var playServicesVersion: String? = "24.30.12",
    var playServicesAvailable: Boolean = true,
    var databaseSizeBytes: Long? = 4096,
    var batteryCapacityMah: Int? = 5000,
) : DeviceEnvironment {
    override fun playServicesVersion() = playServicesVersion

    override fun playServicesAvailable() = playServicesAvailable

    override fun databaseSizeBytes() = databaseSizeBytes

    override fun batteryCapacityMah() = batteryCapacityMah
}
