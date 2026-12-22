package com.bagelorb.dudepark.feature.account

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.datasource.DataSource
import com.bagelorb.dudepark.core.datasource.DataView
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Events of the banner shown over the tabs that display an opened export: *Use my settings* and *Close*. */
class ImportBannerViewModel(private val dataSource: DataSource) : ViewModel() {
    val view: StateFlow<DataView> = dataSource.view

    fun onUseMySettingsChanged(use: Boolean) = dataSource.setUseMySettings(use)

    fun onCloseClicked() {
        viewModelScope.launch { dataSource.close() }
    }

    companion object {
        fun factory(dataSource: DataSource): ViewModelProvider.Factory = viewModelFactory {
            initializer { ImportBannerViewModel(dataSource) }
        }
    }
}

/** "Viewing <file name> · <model> · <range> · Close", with a menu holding the *Use my settings* switch. */
@Composable
fun ImportBanner(view: DataView.Imported, onUseMySettingsChanged: (Boolean) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val info = view.info
    val range = importRangeLabel(info.range, info.zone, all = stringResource(R.string.import_range_all))
    var menuOpen by remember { mutableStateOf(false) }
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.statusBarsPadding().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.import_banner_text, info.fileName, info.deviceModel, range),
                Modifier.weight(1f).padding(vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.import_banner_menu))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.import_banner_use_my_settings)) },
                        trailingIcon = { Switch(checked = view.useMySettings, onCheckedChange = null, enabled = info.hasFileSettings) },
                        enabled = info.hasFileSettings,
                        onClick = { onUseMySettingsChanged(!view.useMySettings) },
                    )
                }
            }
            TextButton(onClick = onClose) { Text(stringResource(R.string.import_banner_close)) }
        }
    }
}
