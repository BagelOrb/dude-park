package com.bagelorb.dudepark.feature.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.exits.AppExit
import com.bagelorb.dudepark.core.exits.Crash
import com.bagelorb.dudepark.core.exits.PastExits
import java.time.ZoneId

/** Why the app stopped before: why Android closed it, and its errors, of which a press shows the trace. */
@Composable
fun PastExitsSection(past: PastExits, zone: ZoneId, modifier: Modifier = Modifier) {
    Column(modifier) {
        AboutTitle(stringResource(R.string.exits_closed))
        past.exits?.forEach { ClosedRow(it, zone) }
        when {
            past.exits == null -> ExitRow(stringResource(R.string.about_value_missing), "")
            past.exits.isEmpty() -> ExitRow(stringResource(R.string.about_value_none), "")
        }
        AboutTitle(stringResource(R.string.exits_errors)) // last: an unfolded trace is long
        past.crashes.forEach { CrashRow(it, zone) }
        if (past.crashes.isEmpty()) ExitRow(stringResource(R.string.about_value_none), "")
    }
}

@Composable
private fun CrashRow(crash: Crash, zone: ZoneId) {
    var isOpen by rememberSaveable(crash.time.toEpochMilli()) { mutableStateOf(false) }
    ExitRow(
        PastExitsText.time(crash.time, zone), PastExitsText.nameOf(crash) + if (isOpen) " ▲" else " ▼",
        Modifier.clickable { isOpen = !isOpen }.padding(vertical = 8.dp),
    )
    if (isOpen) {
        Text("${crash.appVersion} · ${crash.thread}", style = MaterialTheme.typography.bodySmall)
        Text(
            crash.stackTrace, Modifier.padding(bottom = 8.dp),
            style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun ClosedRow(exit: AppExit, zone: ZoneId) {
    ExitRow(PastExitsText.time(exit.time, zone), stringResource(PastExitsText.reason(exit.reason), exit.code))
    exit.description?.let {
        Text(
            it, Modifier.padding(bottom = 4.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ExitRow(time: String, what: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(time, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(what, Modifier.weight(1f), textAlign = TextAlign.End)
    }
}
