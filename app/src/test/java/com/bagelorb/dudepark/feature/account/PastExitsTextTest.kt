package com.bagelorb.dudepark.feature.account

import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.exits.AppExit
import com.bagelorb.dudepark.core.exits.Crash
import com.bagelorb.dudepark.core.exits.ExitReason
import com.bagelorb.dudepark.core.exits.PastExits
import com.bagelorb.dudepark.core.testing.TestKind
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class PastExitsTextTest {
    private val names = mapOf(
        R.string.exits_errors to "Errors", R.string.exits_closed to "App closed", R.string.about_value_none to "none", R.string.about_value_missing to "—",
        R.string.exits_message_left_out to "[left out]", R.string.exit_reason_not_responding to "not responding",
    )

    private fun text(past: PastExits) = PastExitsText.toPlainText(past, ZoneOffset.ofHours(1)) { id, _ -> names.getValue(id) }

    private val crash =
        Crash(Instant.parse("2026-03-05T10:00:07Z"), "0.2-abc1234", "main", "java.lang.IllegalStateException: 52.1234\n\tat a.B.c(B.kt:1)")

    @Test
    fun theCopiedTextHasNeitherTheMessagesNorAndroidsDescriptions() {
        val exit = AppExit(Instant.parse("2026-03-05T10:00:08Z"), ExitReason.NOT_RESPONDING, 6, "Broadcast of content://my-trip.json")

        assertEquals(
            """
            App closed
            2026-03-05 11:00:08: not responding [left out]
            2026-03-05 10:00:00: not responding

            Errors
            2026-03-05 11:00:07 · 0.2-abc1234 · main
            java.lang.IllegalStateException: [left out]
            	at a.B.c(B.kt:1)
            """.trimIndent(),
            text(PastExits(listOf(crash), listOf(exit, AppExit(Instant.parse("2026-03-05T09:00:00Z"), ExitReason.NOT_RESPONDING, 6, null)))),
        )
    }

    @Test
    fun withoutAny() {
        assertEquals("App closed\nnone\n\nErrors\nnone", text(PastExits(emptyList(), emptyList())))
    }

    @Test
    fun whereAndroidKeepsNoListTheExitsAreUnknown() {
        assertEquals("App closed\n—\n\nErrors\nnone", text(PastExits(emptyList(), exits = null)))
    }

    @Test
    fun anErrorIsCalledByItsClassWithoutThePackage() {
        assertEquals("IllegalStateException", PastExitsText.nameOf(crash))
        assertEquals("SQLiteException", PastExitsText.nameOf(crash.copy(stackTrace = "android.database.sqlite.SQLiteException")))
    }
}
