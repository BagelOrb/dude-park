package com.bagelorb.dudepark.core.model

import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/**
 * The system time in the device's zone as it is at each call. `Clock.systemDefaultZone()` fixes the zone when it is made, which in an
 * object that lives as long as the app would keep *Today* in the zone the app started in.
 */
object SystemZoneClock : Clock() {
    override fun getZone(): ZoneId = ZoneId.systemDefault()

    override fun withZone(zone: ZoneId): Clock = system(zone)

    override fun instant(): Instant = Instant.now()
}
