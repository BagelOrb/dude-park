package com.bagelorb.dudepark.feature.account

import com.bagelorb.dudepark.core.export.ExportRange
import com.bagelorb.dudepark.core.testing.TestKind
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class ImportBannerTextTest {
    private val amsterdam = ZoneId.of("Europe/Amsterdam")

    @Test
    fun aRangeWithoutBoundsIsAll() {
        assertEquals("all", importRangeLabel(ExportRange(null, null, "all"), amsterdam, all = "all"))
    }

    @Test
    fun anOpenEndShowsAnEllipsis() {
        val range = ExportRange(Instant.parse("2026-12-20T17:30:00Z"), null, "last24h")

        assertEquals("2026-12-20 18:30 – …", importRangeLabel(range, amsterdam, all = "all"))
    }

    @Test
    fun bothBoundsAreShownInTheSendersZone() {
        val range = ExportRange(Instant.parse("2026-07-03T22:00:00Z"), Instant.parse("2026-07-04T22:00:00Z"), "custom")

        assertEquals("2026-07-04 00:00 – 2026-07-05 00:00", importRangeLabel(range, amsterdam, all = "all"))
    }

    @Test
    fun anOpenStartShowsAnEllipsis() {
        val range = ExportRange(null, Instant.parse("2026-12-20T17:30:00Z"), "custom")

        assertEquals("… – 2026-12-20 18:30", importRangeLabel(range, amsterdam, all = "all"))
    }
}
