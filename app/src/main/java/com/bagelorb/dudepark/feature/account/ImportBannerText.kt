package com.bagelorb.dudepark.feature.account

import android.content.Context
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.datasource.OpenResult
import com.bagelorb.dudepark.core.export.ExportRange
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

/** The range of an export for the banner, in the sender's zone: `from – to` to the minute, an open end as "…", no bounds as [all]. */
fun importRangeLabel(range: ExportRange, zone: ZoneId, all: String): String {
    if (range.from == null && range.to == null) return all
    fun text(instant: java.time.Instant?) = instant?.let { MINUTE.format(it.atZone(zone)) } ?: "…"
    return "${text(range.from)} – ${text(range.to)}"
}

/** Why a file wasn't opened, for a message; [OpenResult.Opened] has none. */
fun openFailureText(context: Context, result: OpenResult): String? = when (result) {
    OpenResult.Opened -> null
    OpenResult.Unreadable -> context.getString(R.string.open_unreadable)
    OpenResult.NotAnExport -> context.getString(R.string.open_not_an_export)
    is OpenResult.TooNew -> context.getString(R.string.open_too_new, result.fileVersion, result.supportedVersion)
    is OpenResult.Invalid -> context.getString(R.string.open_invalid, result.detail)
    OpenResult.Failed -> context.getString(R.string.open_failed)
}
