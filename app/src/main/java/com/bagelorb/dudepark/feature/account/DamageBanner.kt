package com.bagelorb.dudepark.feature.account

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.backup.DatabaseDamage
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Says on Home why the app is empty: the data got damaged. [onRestore] brings back what the backup copy has, and is null where the
 * app makes none. It stays until a backup is restored or [onDismiss].
 */
@Composable
fun DamageBanner(damage: DatabaseDamage, onRestore: (() -> Unit)?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val time = remember {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withZone(ZoneId.systemDefault())
    }
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Row {
            Column(Modifier.weight(1f).padding(start = 16.dp, top = 12.dp)) {
                Text(stringResource(R.string.damage_banner_text))
                damage.lastCopy?.let { Text(stringResource(R.string.damage_banner_copy, time.format(it.madeAt))) }
                if (onRestore != null) TextButton(onClick = onRestore) { Text(stringResource(R.string.data_restore)) }
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.damage_banner_dismiss))
            }
        }
    }
}
