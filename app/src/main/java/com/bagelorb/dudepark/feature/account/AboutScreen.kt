package com.bagelorb.dudepark.feature.account

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import java.time.ZoneId

/** The About screen: wires the ViewModel to [AboutContent]. */
@Composable
fun AboutScreen(viewModel: AboutViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LifecycleResumeEffect(Unit) {
        viewModel.onResumed()
        onPauseOrDispose { }
    }

    AboutContent(state, modifier = modifier)
}

@Composable
fun AboutContent(state: AboutUiState, modifier: Modifier = Modifier) {
    val texts = AboutTexts(
        missing = stringResource(R.string.about_value_missing),
        never = stringResource(R.string.about_value_never),
        none = stringResource(R.string.about_value_none),
        available = stringResource(R.string.about_value_available),
        noPlayServices = stringResource(R.string.about_value_no_play_services),
        notGranted = stringResource(R.string.about_value_not_granted),
        precise = stringResource(R.string.about_value_precise),
        approximate = stringResource(R.string.about_value_approximate),
        denied = stringResource(R.string.about_value_denied),
        granted = stringResource(R.string.about_value_granted),
    )
    val groups = AboutRows.build(state.data, texts, ZoneId.systemDefault())
    val context = LocalContext.current
    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.account_menu_about), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = {
                    val text = AboutRows.toPlainText(groups) { context.getString(it) }
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("About", text))
                }) { Text(stringResource(R.string.about_copy_all)) }
            }
        },
    ) { padding ->
        SelectionContainer {
            Column(Modifier.padding(padding).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                groups.forEach { group ->
                    Text(
                        stringResource(group.title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                    )
                    group.rows.forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(stringResource(row.label), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(row.value, Modifier.weight(1f), textAlign = TextAlign.End)
                        }
                    }
                }
            }
        }
    }
}
