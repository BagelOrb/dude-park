package com.bagelorb.dudepark.feature.account

import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.exits.Crash
import com.bagelorb.dudepark.core.exits.ExitReason
import com.bagelorb.dudepark.core.exits.PastExits
import com.bagelorb.dudepark.core.exits.withoutMessages
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The words for why the app stopped before, on About and in what it copies. */
object PastExitsText {
    private val DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    fun time(time: Instant, zone: ZoneId): String = DATE_TIME.format(time.atZone(zone))

    /** The class of the error, without its package. */
    fun nameOf(crash: Crash): String = crash.stackTrace.lineSequence().first().substringBefore(':').substringAfterLast('.')

    /** The string for [reason]; its argument, where it has one, is the code of the exit. */
    fun reason(reason: ExitReason): Int = REASONS.getValue(reason)

    /**
     * [past] for the clipboard, by [text], which gives a string by its id and argument. The messages of the errors and Android's
     * descriptions stay out, because the copy may end up in a public place and they can name a location or a file.
     */
    fun toPlainText(past: PastExits, zone: ZoneId, text: (id: Int, code: Int) -> String): String {
        val leftOut = text(R.string.exits_message_left_out, 0)
        fun section(title: Int, entries: List<String>?) =
            text(title, 0) + "\n" + when {
                entries == null -> text(R.string.about_value_missing, 0)
                entries.isEmpty() -> text(R.string.about_value_none, 0)
                else -> entries.joinToString("\n")
            }

        val exits = past.exits?.map { exit ->
            val reason = "${time(exit.time, zone)}: ${text(reason(exit.reason), exit.code)}"
            if (exit.description == null) reason else "$reason $leftOut"
        }
        val crashes = past.crashes.map { crash ->
            "${time(crash.time, zone)} · ${crash.appVersion} · ${crash.thread}\n${withoutMessages(crash.stackTrace, leftOut)}"
        }
        return section(R.string.exits_closed, exits) + "\n\n" + section(R.string.exits_errors, crashes)
    }

    private val REASONS = mapOf(
        ExitReason.ERROR to R.string.exit_reason_error,
        ExitReason.NATIVE_ERROR to R.string.exit_reason_native_error,
        ExitReason.NOT_RESPONDING to R.string.exit_reason_not_responding,
        ExitReason.LOW_MEMORY to R.string.exit_reason_low_memory,
        ExitReason.TOO_MANY_RESOURCES to R.string.exit_reason_too_many_resources,
        ExitReason.BY_USER to R.string.exit_reason_by_user,
        ExitReason.PERMISSION_CHANGE to R.string.exit_reason_permission_change,
        ExitReason.UPDATED to R.string.exit_reason_updated,
        ExitReason.SIGNAL to R.string.exit_reason_signal,
        ExitReason.SELF to R.string.exit_reason_self,
        ExitReason.SYSTEM to R.string.exit_reason_system,
        ExitReason.UNKNOWN to R.string.exit_reason_unknown,
    )
}
