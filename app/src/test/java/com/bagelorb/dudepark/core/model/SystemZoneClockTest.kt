package com.bagelorb.dudepark.core.model

import com.bagelorb.dudepark.core.testing.TestKind
import java.time.ZoneId
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class SystemZoneClockTest {
    private val before = TimeZone.getDefault()

    @After
    fun restore() = TimeZone.setDefault(before)

    @Test
    fun theZoneFollowsTheDevice() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Amsterdam"))
        assertEquals(ZoneId.of("Europe/Amsterdam"), SystemZoneClock.zone)

        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        assertEquals(ZoneId.of("Asia/Tokyo"), SystemZoneClock.zone)
    }
}
