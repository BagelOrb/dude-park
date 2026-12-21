package com.bagelorb.dudepark.feature.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bagelorb.dudepark.R

/**
 * The Account tab's root: a list of entries that each open a sub-screen (Settings, Data, About).
 * An entry is added only when what it opens is built.
 */
@Composable
fun AccountMenuScreen(onOpenSettings: () -> Unit, onOpenData: () -> Unit, onOpenAbout: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.statusBarsPadding()) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.account_menu_settings)) },
                modifier = Modifier.clickable(onClick = onOpenSettings),
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text(stringResource(R.string.account_menu_data)) },
                modifier = Modifier.clickable(onClick = onOpenData),
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text(stringResource(R.string.account_menu_about)) },
                modifier = Modifier.clickable(onClick = onOpenAbout),
            )
            HorizontalDivider()
        }
    }
}
